package ru.coursework.aggregator.scheduler;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.awaitility.Awaitility;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import org.slf4j.LoggerFactory;
import ru.coursework.aggregator.config.PollingProperties;
import ru.coursework.aggregator.core.model.AggregatedRecord;
import ru.coursework.aggregator.core.model.FileFormat;
import ru.coursework.aggregator.core.model.QueryRequest;
import ru.coursework.aggregator.core.model.WriteMode;
import ru.coursework.aggregator.core.http.HttpClientException;
import ru.coursework.aggregator.core.source.ApiDataSource;
import ru.coursework.aggregator.core.source.DataSourceRegistry;
import ru.coursework.aggregator.core.storage.DataStorage;
import ru.coursework.aggregator.core.storage.DataStorageFactory;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class PollingSchedulerTest {
    private ExecutorService executor;
    private ScheduledExecutorService delayScheduler;
    private PollingScheduler scheduler;

    @AfterEach
    void tearDown() {
        if (scheduler != null) {
            scheduler.shutdown();
        }
    }

    @Test
    void preparationFailureDoesNotPublishRunningState() {
        setup(1, 1, mock(DataStorage.class));
        when(storageFactory.getStorage(FileFormat.JSON)).thenThrow(new IllegalArgumentException("storage unavailable"));

        assertThrows(IllegalArgumentException.class,
                () -> scheduler.start(List.of(task("weather", "1")), FileFormat.JSON, WriteMode.APPEND, Path.of("data.json")));
        assertFalse(scheduler.isRunning());
        assertTrue(scheduler.getActiveSources().isEmpty());
    }

    @Test
    void unexpectedRuntimeFailureIsLoggedAsError() {
        DataStorage storage = mock(DataStorage.class);
        setup(1, 30, storage);
        when(source.fetchRecords(anyMap())).thenThrow(new IllegalStateException("broken mapper"));

        scheduler.start(List.of(task("weather", "1")), FileFormat.JSON, WriteMode.APPEND, Path.of("data.json"));

        Awaitility.await().atMost(2, TimeUnit.SECONDS)
                .untilAsserted(() -> verify(auditLogger).logEnd("weather", Map.of("id", "1"), "ERROR: broken mapper"));
        scheduler.stop();
    }

    @Test
    void auditEventsIncludeMillisecondTimeApiParamsAndHonestFailureOutcome() throws Exception {
        DataStorage storage = mock(DataStorage.class);
        setup(1, 30, storage, new PollingAuditLogger());
        when(source.fetchRecords(anyMap())).thenThrow(new HttpClientException("HTTP error 503"));

        Logger auditLog = (Logger) LoggerFactory.getLogger("POLL_AUDIT");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        auditLog.addAppender(appender);
        try {
            scheduler.start(List.of(task("weather", "test-1")), FileFormat.JSON, WriteMode.APPEND,
                    Path.of("data.json"));

            Awaitility.await().atMost(2, TimeUnit.SECONDS).until(() -> appender.list.size() >= 2);
            assertEquals(2, appender.list.size());
            assertEquals("[START] weather id=test-1", appender.list.get(0).getFormattedMessage());
            assertEquals("[END] weather id=test-1 ERROR: HTTP error 503",
                    appender.list.get(1).getFormattedMessage());
            assertTrue(appender.list.get(0).getTimeStamp() > 0);
            assertTrue(appender.list.get(1).getTimeStamp() > 0);
        } finally {
            scheduler.stop();
            auditLog.detachAppender(appender);
            appender.stop();
        }

        String loggingConfig = java.nio.file.Files.readString(
                Path.of("src/main/resources/logback-spring.xml"));
        assertTrue(loggingConfig.contains("%d{HH:mm:ss.SSS}"),
                "audit timestamps should use millisecond precision");
    }

    @Test
    void timeoutOutcomeIsNotReportedAsSuccess() {
        setup(1, 30, mock(DataStorage.class));
        when(source.fetchRecords(anyMap())).thenThrow(new HttpClientException("request timed out",
                new java.net.http.HttpTimeoutException("request timed out")));

        scheduler.start(List.of(task("weather", "timeout")), FileFormat.JSON, WriteMode.APPEND,
                Path.of("data.json"));

        Awaitility.await().atMost(2, TimeUnit.SECONDS)
                .untilAsserted(() -> verify(auditLogger).logEnd("weather", Map.of("id", "timeout"), "TIMEOUT"));
        scheduler.stop();
    }

    @Test
    void pollingRepeatsAfterIntervalWithoutRetainingPastDelayFutures() throws Exception {
        setup(1, 1, mock(DataStorage.class));
        AtomicInteger calls = new AtomicInteger();
        when(source.fetchRecords(anyMap())).thenAnswer(invocation -> {
            calls.incrementAndGet();
            return List.of(record());
        });

        scheduler.start(List.of(task("weather", "1")), FileFormat.JSON, WriteMode.APPEND, Path.of("data.json"));
        Awaitility.await().atMost(5, TimeUnit.SECONDS).until(() -> calls.get() >= 3);
        assertEquals(1, retainedTaskStateCount());
        scheduler.stop();
        assertFalse(scheduler.isRunning());
    }

    @Test
    void limitsConcurrentTasksAndStopWaitsForInFlightWork() throws Exception {
        setup(2, 30, mock(DataStorage.class));
        CountDownLatch twoStarted = new CountDownLatch(2);
        CountDownLatch release = new CountDownLatch(1);
        AtomicInteger active = new AtomicInteger();
        AtomicInteger maxActive = new AtomicInteger();
        AtomicInteger calls = new AtomicInteger();
        when(source.fetchRecords(anyMap())).thenAnswer(invocation -> {
            int current = active.incrementAndGet();
            maxActive.accumulateAndGet(current, Math::max);
            int call = calls.incrementAndGet();
            if (call <= 2) {
                twoStarted.countDown();
            }
            try {
                if (!release.await(3, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("test did not release polling task");
                }
            } finally {
                active.decrementAndGet();
            }
            return List.of(record());
        });

        List<QueryRequest> tasks = List.of(task("weather", "1"), task("weather", "2"), task("weather", "3"),
                task("weather", "4"), task("weather", "5"));
        scheduler.start(tasks, FileFormat.JSON, WriteMode.APPEND, Path.of("data.json"));
        assertTrue(twoStarted.await(2, TimeUnit.SECONDS));
        assertEquals(2, maxActive.get());

        CountDownLatch stopStarted = new CountDownLatch(1);
        CountDownLatch stopComplete = new CountDownLatch(1);
        Thread stopper = new Thread(() -> {
            stopStarted.countDown();
            scheduler.stop();
            stopComplete.countDown();
        });
        stopper.start();
        assertTrue(stopStarted.await(1, TimeUnit.SECONDS));
        Awaitility.await().atMost(1, TimeUnit.SECONDS).until(() -> !scheduler.isRunning());
        assertEquals(1, stopComplete.getCount(), "stop must wait for in-flight requests");
        release.countDown();
        assertTrue(stopComplete.await(3, TimeUnit.SECONDS));
        stopper.join(1000);
        assertTrue(maxActive.get() <= 2);

        scheduler.start(List.of(task("weather", "6")), FileFormat.JSON, WriteMode.APPEND, Path.of("data.json"));
        scheduler.stop();
    }

    @Test
    void rejectsMoreThanTheConfiguredTaskSafetyLimit() {
        setup(2, 1, mock(DataStorage.class));
        List<QueryRequest> excessive = java.util.stream.IntStream.range(0, PollingProperties.MAX_TASK_COUNT + 1)
                .mapToObj(index -> task("weather", Integer.toString(index)))
                .toList();
        assertThrows(IllegalArgumentException.class,
                () -> scheduler.start(excessive, FileFormat.JSON, WriteMode.APPEND, Path.of("data.json")));
    }

    private PollingAuditLogger auditLogger;
    private ApiDataSource source;
    private DataStorageFactory storageFactory;

    private void setup(int concurrency, long intervalSeconds, DataStorage storage) {
        setup(concurrency, intervalSeconds, storage, mock(PollingAuditLogger.class));
    }

    private void setup(int concurrency, long intervalSeconds, DataStorage storage, PollingAuditLogger logger) {
        executor = Executors.newFixedThreadPool(concurrency);
        delayScheduler = Executors.newSingleThreadScheduledExecutor();
        source = mock(ApiDataSource.class);
        when(source.getSourceName()).thenReturn("weather");
        DataSourceRegistry registry = new DataSourceRegistry(List.of(source));
        storageFactory = mock(DataStorageFactory.class);
        when(storageFactory.getStorage(FileFormat.JSON)).thenReturn(storage);
        auditLogger = logger;
        PollingProperties properties = new PollingProperties();
        properties.setN(concurrency);
        properties.setT(intervalSeconds);
        scheduler = new PollingScheduler(executor, delayScheduler, registry, storageFactory, auditLogger, properties);
    }

    private QueryRequest task(String sourceName, String id) {
        return new QueryRequest(sourceName, Map.of("id", id));
    }

    private AggregatedRecord record() {
        return new AggregatedRecord("record", "weather", "", Instant.EPOCH, "summary", Map.of());
    }

    private int retainedTaskStateCount() throws Exception {
        Field field = PollingScheduler.class.getDeclaredField("taskStates");
        field.setAccessible(true);
        return ((List<?>) field.get(scheduler)).size();
    }
}
