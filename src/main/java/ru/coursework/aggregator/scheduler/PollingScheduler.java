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
    private final List<TaskState> taskStates = new ArrayList<>();
    private final Set<String> activeSources = new LinkedHashSet<>();
    private volatile boolean running = false;
    private boolean stopping = false;
    private boolean awaitingStop;
    private int inFlightTasks;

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
        Objects.requireNonNull(format, "format must not be null");
        Objects.requireNonNull(writeMode, "writeMode must not be null");
        Objects.requireNonNull(filePath, "filePath must not be null");
        if (tasks.isEmpty()) {
            throw new IllegalArgumentException("At least one polling task must be specified");
        }
        if (tasks.size() > PollingProperties.MAX_TASK_COUNT) {
            throw new IllegalArgumentException(
                    "At most " + PollingProperties.MAX_TASK_COUNT + " polling tasks may be configured"
            );
        }

        RuntimeException submissionFailure = null;
        synchronized (lifecycleLock) {
            if (running || stopping) {
                throw new PollingAlreadyRunningException("Polling is already running or stopping");
            }

            // Prepare storage before publishing a running session or scheduling any work.
            DataStorage storage = dataStorageFactory.getStorage(format);
            if (writeMode == WriteMode.OVERWRITE) {
                storage.save(Collections.emptyList(), filePath, WriteMode.OVERWRITE);
            }

            long currentSession = sessionId.incrementAndGet();
            taskStates.clear();
            activeSources.clear();
            for (QueryRequest task : tasks) {
                TaskState state = new TaskState(task, storage, filePath, currentSession);
                taskStates.add(state);
                activeSources.add(task.sourceName());
            }
            running = true;

            for (TaskState state : taskStates) {
                if (!submitTaskLocked(state)) {
                    submissionFailure = new IllegalStateException("Polling executor rejected a task");
                    awaitingStop = true;
                    stopLocked();
                    break;
                }
            }
            if (submissionFailure == null) {
                log.info("Started polling scheduler (session={}, tasks={}, n={}, t={}s)",
                        currentSession, tasks.size(), properties.getN(), properties.getT());
            }
        }

        if (submissionFailure != null) {
            awaitInFlightTasks();
            throw submissionFailure;
        }
    }

    public void stop() {
        synchronized (lifecycleLock) {
            if (!running && !stopping) {
                return;
            }
            awaitingStop = true;
            stopLocked();
        }
        awaitInFlightTasks();
        log.info("Stopped polling scheduler");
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

    private boolean submitTaskLocked(TaskState state) {
        if (!running || sessionId.get() != state.sessionId || pollingExecutorService.isShutdown()) {
            return false;
        }
        inFlightTasks++;
        try {
            pollingExecutorService.submit(() -> executeTask(state));
            return true;
        } catch (RejectedExecutionException e) {
            completeTask();
            return false;
        }
    }

    private void executeTask(TaskState state) {
        boolean shouldAudit = false;
        String outcome = "ERROR: task did not complete";
        try {
            synchronized (lifecycleLock) {
                if (!running || sessionId.get() != state.sessionId) {
                    return;
                }
            }

            shouldAudit = true;
            try {
                auditLogger.logStart(state.request.sourceName(), state.request.queryParams());
                ApiDataSource source = dataSourceRegistry.getSource(state.request.sourceName());
                List<AggregatedRecord> records = source.fetchRecords(state.request.queryParams());
                state.storage.save(records, state.filePath, WriteMode.APPEND);
                outcome = "OK";
            } catch (HttpClientException e) {
                outcome = isTimeout(e) ? "TIMEOUT" : "ERROR: " + e.getMessage();
            } catch (RuntimeException e) {
                outcome = "ERROR: " + safeMessage(e);
            } finally {
                if (shouldAudit) {
                    try {
                        auditLogger.logEnd(state.request.sourceName(), state.request.queryParams(), outcome);
                    } catch (RuntimeException e) {
                        log.error("Failed to write polling end audit event for '{}'", state.request.sourceName(), e);
                    } finally {
                        scheduleNextRun(state);
                    }
                }
            }
        } finally {
            completeTask();
        }
    }

    private void scheduleNextRun(TaskState state) {
        synchronized (lifecycleLock) {
            if (!running || sessionId.get() != state.sessionId || pollingDelayScheduler.isShutdown()) {
                return;
            }
            try {
                state.delayFuture = pollingDelayScheduler.schedule(
                        () -> runScheduledTask(state),
                        properties.getT(),
                        TimeUnit.SECONDS
                );
            } catch (RejectedExecutionException e) {
                log.error("Polling delay scheduler rejected the next run for '{}'", state.request.sourceName(), e);
                stopLocked();
            }
        }
    }

    private void runScheduledTask(TaskState state) {
        synchronized (lifecycleLock) {
            state.delayFuture = null;
            if (running && sessionId.get() == state.sessionId && !submitTaskLocked(state)) {
                log.error("Polling executor rejected the next run for '{}'", state.request.sourceName());
                stopLocked();
            }
        }
    }

    private void stopLocked() {
        running = false;
        stopping = inFlightTasks > 0;
        sessionId.incrementAndGet();
        for (TaskState state : taskStates) {
            if (state.delayFuture != null) {
                state.delayFuture.cancel(false);
                state.delayFuture = null;
            }
        }
        taskStates.clear();
        activeSources.clear();
    }

    private void completeTask() {
        synchronized (lifecycleLock) {
            inFlightTasks--;
            if (stopping && inFlightTasks == 0 && !awaitingStop) {
                stopping = false;
            }
            lifecycleLock.notifyAll();
        }
    }

    private void awaitInFlightTasks() {
        boolean interrupted = false;
        synchronized (lifecycleLock) {
            while (inFlightTasks > 0) {
                try {
                    lifecycleLock.wait();
                } catch (InterruptedException e) {
                    interrupted = true;
                }
            }
            awaitingStop = false;
            stopping = false;
            lifecycleLock.notifyAll();
        }
        if (interrupted) {
            Thread.currentThread().interrupt();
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
        String message = e.getMessage();
        return message != null && message.toLowerCase().contains("timed out");
    }

    private String safeMessage(RuntimeException e) {
        String message = e.getMessage();
        return message == null || message.isBlank() ? e.getClass().getSimpleName() : message;
    }

    private static final class TaskState {
        private final QueryRequest request;
        private final DataStorage storage;
        private final Path filePath;
        private final long sessionId;
        private ScheduledFuture<?> delayFuture;

        private TaskState(QueryRequest request, DataStorage storage, Path filePath, long sessionId) {
            this.request = request;
            this.storage = storage;
            this.filePath = filePath;
            this.sessionId = sessionId;
        }
    }
}
