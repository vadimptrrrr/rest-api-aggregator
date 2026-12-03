package ru.coursework.aggregator.scheduler;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;
import ru.coursework.aggregator.config.PollingProperties;
import ru.coursework.aggregator.core.http.HttpClientException;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;

import java.net.http.HttpTimeoutException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicLong;

@Component
public class PollingScheduler {
    private static final Logger log = LoggerFactory.getLogger(PollingScheduler.class);

    private final ExecutorService pollingExecutorService;
    private final ScheduledExecutorService pollingDelayScheduler;
    private final DataSourceRegistry dataSourceRegistry;
    private final DataStorageFactory dataStorageFactory;
    private final PollingAuditLogger auditLogger;
    private final PollingProperties properties;

    private final Object lifecycleLock = new Object();
    private final AtomicLong sessionId = new AtomicLong(0);
    private final List<ScheduledFuture<?>> pendingDelays = new ArrayList<>();
    private final Set<String> activeSources = new LinkedHashSet<>();
    private volatile boolean running = false;

    public PollingScheduler(
            ExecutorService pollingExecutorService,
            ScheduledExecutorService pollingDelayScheduler,
            DataSourceRegistry dataSourceRegistry,
            DataStorageFactory dataStorageFactory,
            PollingAuditLogger auditLogger,
            PollingProperties properties
    ) {
        this.pollingExecutorService = Objects.requireNonNull(pollingExecutorService, "pollingExecutorService must not be null");
        this.pollingDelayScheduler = Objects.requireNonNull(pollingDelayScheduler, "pollingDelayScheduler must not be null");
        this.dataSourceRegistry = Objects.requireNonNull(dataSourceRegistry, "dataSourceRegistry must not be null");
        this.dataStorageFactory = Objects.requireNonNull(dataStorageFactory, "dataStorageFactory must not be null");
        this.auditLogger = Objects.requireNonNull(auditLogger, "auditLogger must not be null");
        this.properties = Objects.requireNonNull(properties, "properties must not be null");
    }

    public void start(List<QueryRequest> tasks, FileFormat format, WriteMode writeMode, Path filePath) {
        Objects.requireNonNull(tasks, "tasks must not be null");
        if (tasks.isEmpty()) {
            throw new IllegalArgumentException("At least one polling task must be specified");
        }

        synchronized (lifecycleLock) {
            if (running) {
                throw new PollingAlreadyRunningException("Polling is already running");
            }
            running = true;
            long currentSession = sessionId.incrementAndGet();
            pendingDelays.clear();
            activeSources.clear();
            for (QueryRequest task : tasks) {
                activeSources.add(task.sourceName());
            }

            DataStorage storage = dataStorageFactory.getStorage(format);
            WriteMode effectiveFirstMode = writeMode;

            // If initial mode is OVERWRITE, reset file once before concurrent tasks start appending
            if (effectiveFirstMode == WriteMode.OVERWRITE) {
                storage.save(Collections.emptyList(), filePath, WriteMode.OVERWRITE);
            }

            for (QueryRequest task : tasks) {
                submitTask(task, storage, filePath, currentSession);
            }
            log.info("Started polling scheduler (session={}, tasks={}, n={}, t={}s)",
                    currentSession, tasks.size(), properties.getN(), properties.getT());
        }
    }

    public void stop() {
        synchronized (lifecycleLock) {
            if (!running) {
                return;
            }
            running = false;
            sessionId.incrementAndGet();
            for (ScheduledFuture<?> future : pendingDelays) {
                future.cancel(false);
            }
            pendingDelays.clear();
            activeSources.clear();
            log.info("Stopped polling scheduler");
        }
    }

    @PreDestroy
    public void shutdown() {
        stop();
        pollingDelayScheduler.shutdown();
        pollingExecutorService.shutdown();
        try {
            if (!pollingExecutorService.awaitTermination(10, TimeUnit.SECONDS)) {
                pollingExecutorService.shutdownNow();
            }
            if (!pollingDelayScheduler.awaitTermination(5, TimeUnit.SECONDS)) {
                pollingDelayScheduler.shutdownNow();
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            pollingExecutorService.shutdownNow();
            pollingDelayScheduler.shutdownNow();
        }
    }

    public boolean isRunning() {
        return running;
    }

    public Set<String> getActiveSources() {
        synchronized (lifecycleLock) {
            return Set.copyOf(activeSources);
        }
    }

    public int getConcurrencyLimitN() {
        return properties.getN();
    }

    public long getIntervalSecondsT() {
        return properties.getT();
    }

    private void submitTask(QueryRequest task, DataStorage storage, Path filePath, long taskSession) {
        if (!running || sessionId.get() != taskSession || pollingExecutorService.isShutdown()) {
            return;
        }
        try {
            pollingExecutorService.submit(() -> executeAndReschedule(task, storage, filePath, taskSession));
        } catch (RejectedExecutionException ignored) {
            // Executor is shutting down
        }
    }

    private void executeAndReschedule(QueryRequest task, DataStorage storage, Path filePath, long taskSession) {
        if (!running || sessionId.get() != taskSession) {
            return;
        }

        auditLogger.logStart(task.sourceName(), task.queryParams());
        String outcome = "OK";
        try {
            ApiDataSource source = dataSourceRegistry.getSource(task.sourceName());
            List<AggregatedRecord> records = source.fetchRecords(task.queryParams());
            storage.save(records, filePath, WriteMode.APPEND);
        } catch (HttpClientException e) {
            if (isTimeout(e)) {
                outcome = "TIMEOUT";
            } else {
                outcome = "ERROR: " + e.getMessage();
            }
        } catch (IllegalArgumentException | IllegalStateException e) {
            outcome = "ERROR: " + e.getMessage();
        } finally {
            auditLogger.logEnd(task.sourceName(), task.queryParams(), outcome);
            scheduleNextRun(task, storage, filePath, taskSession);
        }
    }

    private void scheduleNextRun(QueryRequest task, DataStorage storage, Path filePath, long taskSession) {
        synchronized (lifecycleLock) {
            if (!running || sessionId.get() != taskSession || pollingDelayScheduler.isShutdown()) {
                return;
            }
            try {
                ScheduledFuture<?> future = pollingDelayScheduler.schedule(
                        () -> submitTask(task, storage, filePath, taskSession),
                        properties.getT(),
                        TimeUnit.SECONDS
                );
                pendingDelays.add(future);
            } catch (RejectedExecutionException ignored) {
                // Scheduler is shutting down
            }
        }
    }

    private boolean isTimeout(HttpClientException e) {
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof HttpTimeoutException) {
                return true;
            }
            cause = cause.getCause();
        }
        String msg = e.getMessage();
        return msg != null && msg.toLowerCase().contains("timed out");
    }
}
