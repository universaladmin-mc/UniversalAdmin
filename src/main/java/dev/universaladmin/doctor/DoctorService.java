package dev.universaladmin.doctor;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.health.HealthResult;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.BooleanSupplier;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Runs the checks behind {@code /admin doctor}, all at once and each with the
 * same time limit. A check that hangs or throws is a yellow line and nothing
 * more: the page is there for the days on which something is broken.
 *
 * <p>Every check has a thread of its own instead of one from the
 * {@code TaskScheduler}: that one waits for its work when the server stops,
 * and a check of an extension that never ends could keep the few carrier
 * threads busy the database calls need (see ADR 0039). A check that is still
 * running from the last time is not started again.
 */
public final class DoctorService implements AutoCloseable {

    public static final Duration TIME_LIMIT = Duration.ofSeconds(5);

    private final Supplier<List<DoctorCheck>> checks;
    private final Duration limit;
    private final BooleanSupplier databaseSilent;
    private final Logger logger;
    private final Map<Key, Attempt> running = new ConcurrentHashMap<>();
    /** Checks whose failure is in the log already - the page is opened again and again while somebody looks for a fault. */
    private final Set<Key> logged = ConcurrentHashMap.newKeySet();
    /** Checks whose missing answer is in the log as a part of the outage. */
    private final Set<Key> loggedAsOutage = ConcurrentHashMap.newKeySet();
    /** What {@link #await} is waiting for. */
    private final Set<CompletableFuture<?>> awaited = ConcurrentHashMap.newKeySet();
    private volatile boolean closed;

    /**
     * @param checks         what to look at, asked at every run - extensions come and go
     * @param databaseSilent whether the database gives no answer right now
     */
    public DoctorService(Supplier<List<DoctorCheck>> checks, Duration limit, BooleanSupplier databaseSilent, Logger logger) {
        this.checks = checks;
        this.limit = limit;
        this.databaseSilent = databaseSilent;
        this.logger = logger;
    }

    /** Runs every check. Waits for the answers, up to the time limit - never on the main thread. */
    public DoctorReport examine() {
        List<Attempt> attempts = checks.get().stream().map(this::start).toList();
        List<DoctorLine> lines = new ArrayList<>();
        List<Key> unanswered = new ArrayList<>();
        for (Attempt attempt : attempts) {
            lines.addAll(answer(attempt, unanswered));
        }
        if (!unanswered.isEmpty()) {
            logger.warning("Doctor: no answer within " + limit.toSeconds() + " seconds from "
                    + unanswered.stream().map(Key::toString).collect(Collectors.joining(", ")) + ". The database gives none either.");
        }
        return new DoctorReport(lines);
    }

    private Attempt start(DoctorCheck check) {
        Attempt fresh = new Attempt(check, System.nanoTime() + limit.toNanos());
        Attempt current = running.merge(check.id(), fresh, (old, next) -> old.check.equals(next.check) ? old : next);
        if (current == fresh) {
            fresh.thread.start();
            if (closed) {
                fresh.end(); // close() may have been through already
            }
        }
        return current;
    }

    /**
     * Waits for something the report needs from elsewhere, such as the main
     * thread, which answers nobody any more once the server stops.
     *
     * @throws CancellationException when the server stops
     */
    <T> T await(CompletableFuture<T> answer, Duration atMost) throws InterruptedException, ExecutionException, TimeoutException {
        awaited.add(answer);
        try {
            if (closed) {
                answer.cancel(false); // close() may have been through already
            }
            return answer.get(atMost.toNanos(), TimeUnit.NANOSECONDS);
        } finally {
            awaited.remove(answer);
        }
    }

    /**
     * For a report that is about to replace the last one: once the server
     * stops, every check seems to hang and every module to be switched off.
     *
     * @throws CancellationException when the server stops
     */
    void ensureRunning() {
        if (closed) {
            throw new CancellationException("The server is stopping");
        }
    }

    /**
     * When the server stops: whoever waits for a check gets the answer that
     * there is none, right away. Otherwise one that hangs would hold up the
     * {@code TaskScheduler}, which waits for the work it was given.
     */
    @Override
    public void close() {
        closed = true;
        running.values().forEach(Attempt::end);
        awaited.forEach(answer -> answer.cancel(false));
    }

    /** @param unanswered gets the check if it hangs during an outage - these are one line in the log, all together */
    private List<DoctorLine> answer(Attempt attempt, List<Key> unanswered) {
        DoctorCheck check = attempt.check;
        try {
            List<HealthResult> results = attempt.answer.get(Math.max(0, attempt.deadline - System.nanoTime()), TimeUnit.NANOSECONDS);
            logged.remove(check.id());
            loggedAsOutage.remove(check.id());
            return results.stream()
                    .map(result -> new DoctorLine(check.id(), check.name(), result, check.builtIn()))
                    .toList();
        } catch (TimeoutException e) {
            return noAnswer(attempt, unanswered);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return failed(check, HealthResult.warn("doctor.no-answer", limit.toSeconds()));
        } catch (CancellationException e) {
            return failed(check, HealthResult.warn("doctor.no-answer", limit.toSeconds())); // the server stops
        } catch (ExecutionException e) {
            if (attempt.overdue) {
                return noAnswer(attempt, unanswered);
            }
            if (logged.add(check.id())) {
                logger.log(Level.WARNING, "Doctor: the check " + check.id() + " failed.", e.getCause());
            }
            return failed(check, HealthResult.warn("doctor.threw", ErrorText.cause(e).getClass().getSimpleName()));
        }
    }

    private List<DoctorLine> noAnswer(Attempt attempt, List<Key> unanswered) {
        DoctorCheck check = attempt.check;
        StackTraceElement[] where = attempt.thread.getStackTrace();
        if (databaseSilent.getAsBoolean()) {
            if (loggedAsOutage.add(check.id())) {
                unanswered.add(check.id());
            }
        } else if (logged.add(check.id())) {
            TimeoutException hanging = new TimeoutException("It is waiting here");
            hanging.setStackTrace(where);
            logger.log(Level.WARNING, "Doctor: the check " + check.id() + " gave no answer within " + limit.toSeconds()
                    + " seconds.", hanging);
        }
        attempt.overdue = true;
        attempt.thread.interrupt();
        return failed(check, check.unanswered() != null ? check.unanswered()
                : HealthResult.warn("doctor.no-answer", limit.toSeconds()));
    }

    private static List<DoctorLine> failed(DoctorCheck check, HealthResult result) {
        return List.of(new DoctorLine(check.id(), check.name(), result, true));
    }

    /** One run of one check. */
    private final class Attempt {

        private final DoctorCheck check;
        private final long deadline;
        private final CompletableFuture<List<HealthResult>> answer = new CompletableFuture<>();
        private final Thread thread;
        /** Its time is up. How it ends now, interrupted, is no answer for others who wait for it as well. */
        private volatile boolean overdue;

        private Attempt(DoctorCheck check, long deadline) {
            this.check = check;
            this.deadline = deadline;
            this.thread = Thread.ofPlatform().daemon().name("UniversalAdmin doctor - " + check.id()).unstarted(this::run);
        }

        private void end() {
            answer.cancel(false);
            thread.interrupt();
        }

        private void run() {
            try {
                answer.complete(List.copyOf(check.body().run()));
            } catch (Throwable t) { // whatever an extension throws, a missing class included, is its line
                answer.completeExceptionally(t);
            } finally {
                running.remove(check.id(), this);
            }
        }
    }
}
