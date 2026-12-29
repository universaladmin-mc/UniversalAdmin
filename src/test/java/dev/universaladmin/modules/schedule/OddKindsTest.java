package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.io.IOException;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.MockedStatic;

/** Kinds of tasks come from extensions, and extensions have mistakes: those cost the task, not the schedule. */
class OddKindsTest extends ScheduleBench {

    private static final What ODD = new What("odd", 0);

    private final Server server = new Server("local");

    private void odd(SchedulePlan plan, Kind kind) {
        server.operations.kinds.register(kind);
        server.create("Odd", plan, ODD);
    }

    @Test
    void aCountdownThatNeverSaysItIsOverIsGivenUp() {
        clock.set("2026-06-10T12:00:01");
        server.create("Backup", new SchedulePlan.Every(60), new What("clean-up", 60));

        server.pass(Duration.ofMinutes(64));
        assertTrue(server.only().countingDown(), "it may be a slow one");
        server.pass(Duration.ofMinutes(2));
        assertFalse(server.only().countingDown());
        assertEquals("schedule.result.no-answer", server.only().state().outcome().key().value());

        server.pass(Duration.ofHours(4));
        assertEquals(5, server.operations.starts.size());
    }

    /** Six minutes backwards are not six minutes of waiting. */
    @Test
    void aClockThatIsSetDoesNotEndACountdown() {
        clock.set("2026-06-10T19:44:59");
        server.create("Clean-up", daily("20:00"), CLEAN_UP);
        server.pass(Duration.ofMinutes(5));

        clock.advance(Duration.ofHours(1));
        server.pass(Duration.ofMinutes(5));

        assertTrue(server.only().countingDown());
    }

    @Test
    void aRunThatIsNotDoneIsNotStartedAgain() {
        List<CompletableFuture<TaskOutcome>> runs = new ArrayList<>();
        odd(new SchedulePlan.Every(1), new Kind("odd", server.operations) {
            @Override
            public TaskRun start(TaskStart start) {
                runs.add(new CompletableFuture<>());
                return TaskRun.of(runs.getLast());
            }
        });

        server.pass(Duration.ofMinutes(5));
        assertEquals(1, runs.size());
        assertTrue(server.only().running());
        assertEquals("schedule.result.still-running", server.only().state().outcome().key().value());
        assertEquals("schedule.error.still-running", server.service.run(server.only().task().id(), null).join().key().value());

        runs.getFirst().complete(TaskOutcome.done(MessageKey.of("test.done")));
        assertFalse(server.only().running());
        assertEquals("test.done", server.only().state().outcome().key().value());
        server.pass(Duration.ofMinutes(1));
        assertEquals(2, runs.size());
    }

    @Test
    void aRunThatNeverEndsIsGivenUpAfterADay() {
        odd(daily("13:00"), new Kind("odd", server.operations) {
            @Override
            public TaskRun start(TaskStart start) {
                operations.starts.add(new Start(start.taskName(), clock.instant(), start.remaining(), 0));
                return TaskRun.of(new CompletableFuture<>());
            }
        });

        server.pass(Duration.ofHours(24));
        assertTrue(server.only().running(), "a backup may take long");

        server.pass(Duration.ofHours(48));
        assertEquals(3, server.operations.starts.size(), "in time for the next day");
    }

    @Test
    void aLeadThatIsNullNegativeOrFailsIsNone() {
        for (int mistake = 0; mistake < 3; mistake++) {
            int which = mistake;
            repository.tasks.clear();
            Server server = new Server("local");
            server.operations.kinds.register(new Kind("odd", server.operations) {
                @Override
                public Duration lead(TaskOptions options) {
                    return switch (which) {
                        case 0 -> null;
                        case 1 -> Duration.ofMinutes(-5);
                        default -> throw new IllegalStateException("boom");
                    };
                }
            });
            server.create("Odd", new SchedulePlan.Every(1), ODD);
            server.pass(Duration.ofMinutes(3));

            assertEquals(3, server.operations.starts.size());
            assertEquals(Duration.ZERO, server.only().lead());
        }
    }

    /** Ten minutes of warnings, every five minutes: possible once an extension changes what its lead is. */
    @Test
    void aLeadIsShorterThanTheTimeBetweenTwoRuns() {
        odd(new SchedulePlan.Every(5), new Kind("odd", server.operations) {
            @Override
            public Duration lead(TaskOptions options) {
                return Duration.ofMinutes(10);
            }

            @Override
            public TaskRun start(TaskStart start) {
                operations.starts.add(new Start(start.taskName(), clock.instant(), start.remaining(), 0));
                return TaskRun.of(TaskOutcome.done(MessageKey.of("test.done")));
            }
        });

        assertEquals(Duration.ofMinutes(5).minusSeconds(1), server.only().lead());
        server.pass(Duration.ofMinutes(20));
        assertEquals(5, server.operations.starts.size());
    }

    @Test
    void aRunThatIsNullFailed() {
        odd(new SchedulePlan.Every(1), new Kind("odd", server.operations) {
            @Override
            public TaskRun start(TaskStart start) {
                return null;
            }
        });

        server.pass(Duration.ofMinutes(1));

        assertEquals("schedule.result.error", server.only().state().outcome().key().value());
        assertFalse(server.only().running());
    }

    @Test
    void anOutcomeThatIsNullFailed() {
        odd(new SchedulePlan.Every(1), new Kind("odd", server.operations) {
            @Override
            public TaskRun start(TaskStart start) {
                return TaskRun.of(CompletableFuture.completedFuture(null));
            }
        });

        server.pass(Duration.ofMinutes(1));

        assertEquals("schedule.result.error", server.only().state().outcome().key().value());
    }

    /** Over before it began: a countdown of one second, or one that was refused. */
    @Test
    void aCountdownMayBeOverBeforeItIsReturned() {
        odd(new SchedulePlan.Every(1), new Kind("odd", server.operations) {
            @Override
            public TaskRun start(TaskStart start) {
                start.finished(TaskOutcome.done(MessageKey.of("test.quick")));
                return TaskRun.countdown(TaskOutcome.done(MessageKey.of("test.announced")), movedTo -> { });
            }
        });

        server.pass(Duration.ofMinutes(1));

        assertFalse(server.only().countingDown());
        assertEquals("test.quick", server.only().state().outcome().key().value());
    }

    /** What it says about a run that staff called off long ago is not about the next one. */
    @Test
    void anOutcomeAfterTheEndIsIgnored() {
        clock.set("2026-06-10T19:44:59");
        long id = server.create("Clean-up", daily("20:00"), CLEAN_UP);
        server.pass(Duration.ofMinutes(1));
        TaskStart first = server.operations.last;
        server.service.skip(id, "A");
        server.service.run(id, null).join();

        first.finished(TaskOutcome.done(MessageKey.of("test.late")));

        assertTrue(server.only().countingDown());
        assertEquals("test.done", server.only().state().outcome().key().value());
    }

    @Test
    void whatIsRememberedAfterTheEndIsKept() {
        server.create("Tips", new SchedulePlan.Every(1), MESSAGE);
        server.pass(Duration.ofMinutes(1));

        server.operations.last.remember(42);

        assertEquals(42, new Server("local").only().state().memory());
    }

    /** Kotlin throws checked exceptions without saying so, and its {@code TODO()} is an {@code Error}. */
    @ParameterizedTest
    @MethodSource("failures")
    void aKindThatFailsInAnyWayCostsOnlyItsOwnRun(Throwable failure) {
        List<LogRecord> logged = new ArrayList<>();
        Operations operations = new Operations();
        boolean[] repaired = {false};
        operations.kinds.register(new Kind("odd", operations) {
            @Override
            public Duration lead(TaskOptions options) {
                return OddKindsTest.fail(failure);
            }

            @Override
            public TaskRun start(TaskStart start) {
                return repaired[0] ? super.start(start) : OddKindsTest.fail(failure);
            }
        });
        for (What what : List.of(ODD, MESSAGE)) {
            repository.save(new ScheduledTask(0, what.kind(), null, true, new SchedulePlan.Every(1), Key.of("test", what.kind()),
                    TaskOptions.NONE, "Admin", clock.instant(), clock.instant()));
        }
        ScheduleService service = new ScheduleService(repository, new Kinds(operations.kinds, logger(logged)), operations.host,
                network("local", false), INLINE, clock, () -> BERLIN, logger(logged));

        assertTrue(service.reload().isDone());
        assertTrue(service.loaded());
        pass(service, 60);
        assertEquals("schedule.result.error", service.find("odd").orElseThrow().state().outcome().key().value());
        assertEquals(List.of("The kind of scheduled task test:odd of test failed at lead", "The scheduled task \"odd\" (test:odd of test) failed"),
                logged.stream().map(LogRecord::getMessage).toList());

        repaired[0] = true;
        pass(service, 60);
        assertEquals(1, operations.count("odd"));
        assertEquals(2, operations.count("message"));
    }

    private void pass(ScheduleService service, int seconds) {
        for (int second = 0; second < seconds; second++) {
            clock.advance(Duration.ofSeconds(1));
            service.tick();
        }
    }

    static List<Throwable> failures() {
        return List.of(new IllegalStateException("x"), new IOException("x"), new AssertionError("x"), new StackOverflowError("x"));
    }

    @SuppressWarnings("unchecked")
    private static <T, E extends Throwable> T fail(Throwable failure) throws E {
        throw (E) failure;
    }

    /** Whoever reads the log has to know what to update. */
    @Test
    void theLogNamesThePluginAKindComesFrom() {
        Kind kind = new Kind("odd", server.operations);
        JavaPlugin plugin = mock(JavaPlugin.class);
        when(plugin.getName()).thenReturn("Broadcaster");
        TaskKindRegistry registry = new TaskKindRegistry();
        registry.register(kind);
        try (MockedStatic<JavaPlugin> plugins = mockStatic(JavaPlugin.class)) {
            plugins.when(() -> JavaPlugin.getProvidingPlugin(kind.getClass())).thenReturn(plugin);

            assertEquals("test:odd of Broadcaster", Kinds.describe(kind.id(), new Kinds(registry, LOGGER).get(kind.id()).orElseThrow()));
        }
    }

    /** Every question at once, as the menu and the command ask them. */
    @Test
    void aKindThatOnlyFailsStillHasAnswers() {
        TaskKindRegistry registry = new TaskKindRegistry();
        Key id = Key.of("test", "worst");
        registry.register(new Worst(id));
        List<LogRecord> logged = new ArrayList<>();
        Kinds kinds = new Kinds(registry, logger(logged));

        TaskKind kind = kinds.get(id).orElseThrow();
        for (int round = 0; round < 3; round++) {
            assertEquals("schedule.kind-nameless", kind.name().value());
            assertEquals("schedule.kind-broken", kind.description().value());
            assertEquals(Material.PAPER, kind.icon());
            assertEquals(TaskOptions.NONE, kind.usual());
            assertTrue(kind.check(TaskOptions.NONE).isPresent());
            assertNull(kind.summary(TaskOptions.NONE));
            assertEquals(List.of(), kind.details(TaskOptions.NONE));
            assertNull(kind.permissions(TaskOptions.NONE), "nobody knows, so nobody may");
            assertTrue(kind.unavailable().isPresent());
            assertEquals(Duration.ZERO, kind.shortestInterval());
            assertEquals(Duration.ZERO, kind.lead(TaskOptions.NONE));
            assertFalse(kind.routine());
            assertFalse(kind.stopsServer());
            assertTrue(kind.skip(TaskOptions.NONE).isPresent());
        }

        assertTrue(logged.size() >= 10 && logged.size() <= 14, "each question is logged once, not every second: " + logged.size());
        assertSame(kind, kinds.get(id).orElseThrow());
    }

    private static Logger logger(List<LogRecord> records) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord entry) {
                records.add(entry);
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

    private record Worst(Key id) implements TaskKind {

        private static <T> T boom() {
            throw new IllegalStateException("boom");
        }

        @Override
        public MessageKey name() {
            return boom();
        }

        @Override
        public MessageKey description() {
            return boom();
        }

        @Override
        public Material icon() {
            return null;
        }

        @Override
        public TaskOptions usual() {
            return null;
        }

        @Override
        public Optional<ValidationError> check(TaskOptions options) {
            return boom();
        }

        @Override
        public String summary(TaskOptions options) {
            return boom();
        }

        @Override
        public List<Component> details(TaskOptions options) {
            return null;
        }

        @Override
        public List<PermissionNode> permissions(TaskOptions options) {
            return boom();
        }

        @Override
        public Optional<MessageKey> unavailable() {
            return null;
        }

        @Override
        public Duration shortestInterval() {
            return null;
        }

        @Override
        public Duration lead(TaskOptions options) {
            return boom();
        }

        @Override
        public boolean routine() {
            return boom();
        }

        @Override
        public boolean stopsServer() {
            return boom();
        }

        @Override
        public Optional<TaskOutcome> skip(TaskOptions options) {
            return boom();
        }

        @Override
        public TaskRun start(TaskStart start) {
            return boom();
        }
    }
}
