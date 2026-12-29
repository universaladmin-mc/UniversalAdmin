package dev.universaladmin.doctor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthCheck;
import dev.universaladmin.health.HealthCheckRegistry;
import dev.universaladmin.health.HealthResult;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.MessageKey;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;

/** The page is there for the days on which something is broken - no check may take it down or keep it waiting. */
@Timeout(60)
class DoctorServiceTest {

    /**
     * For checks that hang. No test may expect another check to answer within
     * it: a machine with too much to do starts a thread later than that.
     */
    private static final Duration LIMIT = Duration.ofSeconds(1);
    private static final Duration PATIENT = Duration.ofSeconds(30);

    private final List<DoctorCheck> checks = new ArrayList<>();
    private final List<LogRecord> log = new ArrayList<>();
    private final CountDownLatch end = new CountDownLatch(1);
    private boolean silent;
    private final DoctorService doctor = new DoctorService(() -> List.copyOf(checks), PATIENT, () -> silent, logger());
    private final DoctorService impatient = new DoctorService(() -> List.copyOf(checks), LIMIT, () -> silent, logger());

    private Logger logger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                log.add(record);
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    @AfterEach
    void letHangingChecksEnd() {
        end.countDown();
    }

    private void check(String id, DoctorCheck.Body body) {
        checks.add(DoctorCheck.core(id, body));
    }

    private static List<String> summary(DoctorReport report) {
        return report.lines().stream().map(line -> line.check().name() + " " + line.result().message()).toList();
    }

    /** Looks again until the answer is there, for checks that are not the ones hanging. */
    private static void assertSoon(List<String> expected, DoctorService service) throws InterruptedException {
        List<String> last = summary(service.examine());
        for (int i = 0; i < 50 && !last.equals(expected); i++) {
            Thread.sleep(20);
            last = summary(service.examine());
        }
        assertEquals(expected, last);
    }

    /** Does not even listen when it is interrupted. */
    private List<HealthResult> hang() {
        while (true) {
            try {
                if (end.await(10, TimeUnit.SECONDS)) {
                    return List.of(HealthResult.ok("late"));
                }
            } catch (InterruptedException ignored) {
                // what a check of an extension may do, too
            }
        }
    }

    @Test
    void theWorstComesFirstAndTheOrderOfTheChecksStays() {
        check("a", () -> List.of(HealthResult.ok("fine")));
        check("b", () -> List.of(HealthResult.warn("hint")));
        check("c", () -> List.of(HealthResult.fail("broken"), HealthResult.ok("half")));
        check("d", () -> List.of(HealthResult.warn("hint")));
        check("e", List::of);

        DoctorReport report = doctor.examine();

        assertEquals(List.of("c broken", "b hint", "d hint", "a fine", "c half"), summary(report));
        assertEquals(3, report.findings().size());
        assertEquals(List.of("a"), report.fine().stream().map(line -> line.check().name()).toList(),
                "a check that found something is not among the green ones");
    }

    @Test
    void aCheckThatHangsIsOneYellowLineAndTheOthersAnswer() throws Exception {
        check("hanging", this::hang);
        check("fine", () -> List.of(HealthResult.ok("fine")));

        DoctorLine hanging = impatient.examine().lines().getFirst();

        assertEquals("doctor.no-answer", hanging.result().message().value());
        assertEquals(HealthStatus.WARN, hanging.result().status());
        assertSoon(List.of("hanging doctor.no-answer", "fine fine"), impatient);
    }

    @Test
    void severalHangingChecksWaitAtTheSameTime() {
        for (int i = 0; i < 10; i++) {
            check("hanging-" + i, this::hang);
        }

        long started = System.nanoTime();
        assertEquals(10, impatient.examine().findings().size());

        assertTrue(Duration.ofNanos(System.nanoTime() - started).compareTo(LIMIT.multipliedBy(8)) < 0,
                "one after the other it would be ten times the limit");
    }

    @Test
    void aCheckThatStillHangsIsNotStartedAgain() {
        AtomicInteger starts = new AtomicInteger();
        check("hanging", () -> {
            starts.incrementAndGet();
            return hang();
        });

        DoctorService service = new DoctorService(() -> List.copyOf(checks), DoctorService.TIME_LIMIT, () -> silent, logger());

        for (int i = 0; i < 5; i++) {
            assertEquals(List.of("hanging doctor.no-answer"), summary(service.examine()));
        }

        assertEquals(1, starts.get());
        assertEquals(1, log.size(), "in the log once, with where it hangs");
        assertTrue(log.getFirst().getThrown().getStackTrace().length > 0);
    }

    @Test
    void aCheckIsInterruptedAfterItsTimeAndRunsAgainNextTime() throws Exception {
        CountDownLatch interrupted = new CountDownLatch(1);
        AtomicInteger starts = new AtomicInteger();
        check("slow", () -> {
            if (starts.incrementAndGet() > 1) {
                return List.of(HealthResult.ok("fine"));
            }
            try {
                Thread.sleep(60_000);
            } catch (InterruptedException e) {
                interrupted.countDown();
            }
            return List.of();
        });

        assertEquals(List.of("slow doctor.no-answer"), summary(impatient.examine()));
        interrupted.await();

        assertSoon(List.of("slow fine"), impatient);
    }

    @Test
    void twoWhoLookAtTheSameTimeShareOneRun() throws Exception {
        AtomicInteger starts = new AtomicInteger();
        CountDownLatch running = new CountDownLatch(1);
        CountDownLatch go = new CountDownLatch(1);
        check("shared", () -> {
            starts.incrementAndGet();
            running.countDown();
            go.await();
            return List.of(HealthResult.ok("fine"));
        });

        CompletableFuture<DoctorReport> first = CompletableFuture.supplyAsync(doctor::examine);
        running.await();
        FutureTask<DoctorReport> second = new FutureTask<>(doctor::examine);
        Thread viewer = Thread.ofPlatform().daemon().start(second);
        while (viewer.getState() != Thread.State.TIMED_WAITING) { // until it waits for the answer
            Thread.sleep(5);
        }
        go.countDown();

        assertEquals(List.of("shared fine"), summary(first.get()));
        assertEquals(List.of("shared fine"), summary(second.get()));
        assertEquals(1, starts.get());
    }

    @Test
    void whateverACheckThrowsIsAYellowLine() {
        check("exception", () -> {
            throw new IllegalStateException("outer", new IOException("inner"));
        });
        check("other-version", () -> {
            throw new NoSuchMethodError("dev.example.Gone.method()");
        });
        check("nothing", () -> null);
        check("half", () -> Arrays.asList(HealthResult.ok("fine"), null));
        check("fine", () -> List.of(HealthResult.ok("fine")));

        DoctorReport report = doctor.examine();
        doctor.examine();

        assertEquals(List.of("exception doctor.threw", "other-version doctor.threw", "nothing doctor.threw", "half doctor.threw",
                "fine fine"), summary(report));
        assertEquals(List.of("IOException"), report.lines().getFirst().result().arguments());
        assertEquals(4, log.size(), "each once, however often the page is opened");
    }

    /** Where they wait is known then, and the outage is in the log as well. */
    @Test
    void checksWithoutAnAnswerDuringAnOutageAreOneLine() {
        silent = true;
        check("database", this::hang);
        check("network", this::hang);

        impatient.examine();
        impatient.examine();

        assertEquals(1, log.size());
        assertNull(log.getFirst().getThrown());
        assertEquals("Doctor: no answer within 1 seconds from core:database, core:network. The database gives none either.",
                log.getFirst().getMessage());

        silent = false;
        impatient.examine();
        assertEquals(3, log.size(), "whatever still hangs once the database answers has another reason");
        assertNotNull(log.getLast().getThrown());
    }

    /** Staff who have just joined and the one who typed the command wait for the same run - for one of them its time is up first. */
    @Test
    void aCheckThatRanOutOfTimeForSomebodyElseHasNotFailed() throws Exception {
        silent = true;
        CompletableFuture<Thread> running = new CompletableFuture<>();
        check("network", () -> {
            running.complete(Thread.currentThread());
            return new CompletableFuture<List<HealthResult>>().get(); // ends when it is interrupted, as our own do
        });
        CompletableFuture<DoctorReport> first = CompletableFuture.supplyAsync(impatient::examine);
        Thread network = running.join();
        Thread.sleep(LIMIT.dividedBy(2));
        check("before", () -> {
            network.join(); // the second one gets to it when the first one has interrupted it
            return List.of(HealthResult.ok("fine"));
        });
        Collections.reverse(checks);

        DoctorReport second = impatient.examine();

        assertEquals(List.of("network doctor.no-answer"), summary(first.join()));
        assertEquals(List.of("network doctor.no-answer", "before fine"), summary(second));
        assertEquals(1, log.size());
        assertNull(log.getFirst().getThrown());
    }

    @Test
    void theDatabaseSaysItselfWhatNoAnswerMeans() {
        checks.add(DoctorCheck.core("database", this::hang, DatabaseCheck.UNANSWERED));

        DoctorLine line = impatient.examine().lines().getFirst();

        assertEquals(HealthStatus.FAIL, line.result().status());
        assertEquals("doctor.database.no-answer", line.result().message().value());
    }

    @Test
    void aReloadedExtensionGetsANewAnswerWhileItsOldCheckStillHangs() throws Exception {
        HealthCheckRegistry registry = new HealthCheckRegistry();
        DoctorService service = new DoctorService(() -> registry.all().stream().map(DoctorCheck::of).toList(), LIMIT, () -> silent, logger());
        Key id = Key.of("example", "bot");
        registry.register(entry(id, () -> hang().getFirst()));
        assertEquals(List.of("bot doctor.no-answer"), summary(service.examine()));

        registry.unregister(id);
        registry.register(entry(id, () -> HealthResult.ok("fine")));

        assertSoon(List.of("bot fine"), service);
    }

    @Test
    void whatAnExtensionPassesIsNotTakenForOurOwnWords() {
        HealthCheckRegistry registry = new HealthCheckRegistry();
        registry.register(entry(Key.of("example", "bot"), () -> HealthResult.warn("example.bot", "token")));
        List<DoctorCheck> all = new ArrayList<>(registry.all().stream().map(DoctorCheck::of).toList());
        all.add(DoctorCheck.core("disk", () -> List.of(HealthResult.warn("doctor.disk.low"))));

        List<DoctorLine> lines = new DoctorService(() -> all, PATIENT, () -> silent, logger()).examine().lines();

        assertEquals(List.of(false, true), lines.stream().map(DoctorLine::ownWords).toList());
        assertFalse(DoctorCheck.of(entry(Key.core("disk"), () -> null)).builtIn(), "what counts is who made it, not what it calls itself");
    }

    /** Whatever is in our lines may be in the report, so nobody else can put one there. */
    @Test
    void theNamespaceOfUniversalAdminIsTaken() {
        HealthCheckRegistry registry = new HealthCheckRegistry();
        HealthCheckRegistry.Entry entry = entry(Key.core("disk"), () -> HealthResult.ok("example.bot"));

        assertThrows(IllegalArgumentException.class, () -> registry.register(entry));
        assertTrue(registry.all().isEmpty());
    }

    @Test
    void aCheckThatDoesNotConcernThisServerHasNoLine() {
        HealthCheckRegistry registry = new HealthCheckRegistry();
        registry.register(entry(Key.of("example", "bot"), () -> null));
        registry.register(entry(Key.of("example", "web"), () -> HealthResult.ok("fine")));

        assertEquals(List.of("web fine"),
                summary(new DoctorService(() -> registry.all().stream().map(DoctorCheck::of).toList(), PATIENT, () -> silent, logger()).examine()));
        assertEquals(List.of(), log);
    }

    /** Somebody looks at the page while the server stops: that must not cost the five seconds. */
    @Test
    void whenTheServerStopsNobodyWaitsAnyLonger() throws Exception {
        CountDownLatch running = new CountDownLatch(1);
        check("hanging", () -> {
            running.countDown();
            return hang();
        });
        CompletableFuture<DoctorReport> viewer = CompletableFuture.supplyAsync(doctor::examine);
        running.await();

        doctor.close();

        assertEquals(List.of("hanging doctor.no-answer"), summary(viewer.get(PATIENT.toSeconds() / 2, TimeUnit.SECONDS)));
        check("other", this::hang);
        assertEquals(List.of("hanging doctor.no-answer", "other doctor.no-answer"),
                summary(CompletableFuture.supplyAsync(doctor::examine).get(PATIENT.toSeconds() / 2, TimeUnit.SECONDS)), "nor for a new one");
    }

    /** The report asks the main thread, and that one is busy with the stop. */
    @Test
    void whenTheServerStopsTheReportDoesNotWaitForTheMainThread() throws Exception {
        CompletableFuture<String> never = new CompletableFuture<>();
        CompletableFuture<String> report = CompletableFuture.supplyAsync(() -> await(never));
        assertThrows(TimeoutException.class, () -> report.get(100, TimeUnit.MILLISECONDS), "it waits");

        doctor.close();

        ExecutionException stopped = assertThrows(ExecutionException.class, () -> report.get(PATIENT.toSeconds() / 2, TimeUnit.SECONDS));
        assertInstanceOf(CancellationException.class, stopped.getCause());
        assertThrows(CancellationException.class, () -> doctor.await(new CompletableFuture<>(), PATIENT), "nor afterwards");
    }

    /** Every check "did not answer" then, and the last report is worth more than that. */
    @Test
    void whatWasFoundWhileTheServerStoppedReplacesNoReport() {
        doctor.ensureRunning();
        doctor.close();
        assertThrows(CancellationException.class, doctor::ensureRunning);
    }

    @Test
    void whatTheReportWaitsForIsHandedOn() throws Exception {
        assertEquals("answer", doctor.await(CompletableFuture.completedFuture("answer"), PATIENT));
        assertThrows(TimeoutException.class, () -> doctor.await(new CompletableFuture<>(), Duration.ofMillis(20)));
    }

    private String await(CompletableFuture<String> answer) {
        try {
            return doctor.await(answer, PATIENT);
        } catch (InterruptedException | ExecutionException | TimeoutException e) {
            throw new IllegalStateException(e);
        }
    }

    private static HealthCheckRegistry.Entry entry(Key id, HealthCheck check) {
        return new HealthCheckRegistry.Entry(id, MessageKey.of("name"), check);
    }
}
