package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.schedule.action.ScheduleActions;
import dev.universaladmin.modules.schedule.action.ScheduleActions.PostponeInput;
import dev.universaladmin.modules.schedule.action.ScheduleActions.SkipInput;
import dev.universaladmin.modules.schedule.command.ScheduleCommand;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** What the buttons in the chat run. */
class ScheduleCommandTest extends ScheduleBench {

    private static final Instant RUN = Instant.ofEpochSecond(1_781_056_800);

    private final ActionExecutor executor = mock(ActionExecutor.class);
    private Server server;
    private ScheduleCommand command;

    @BeforeEach
    void setUp() {
        server = new Server("local");
        server.create("Nightly restart", daily("04:00"), RESTART);
        command = new ScheduleCommand(server.service, new ScheduleTexts(RealMessages.load("en_US"), server.kinds, () -> "en_US"), null);
        when(executor.execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(ActionResult.success(RUN)));
    }

    @Test
    void aButtonSaysWhichRunItMeans() {
        run("skip", "#1", "@1781056800");
        verify(executor).execute(eq(ScheduleActions.SKIP), any(), eq(new SkipInput(1, "Nightly restart", RUN)));

        run("postpone", "#1", "30m", "@1781056800");
        verify(executor).execute(eq(ScheduleActions.POSTPONE), any(), eq(new PostponeInput(1, "Nightly restart", Duration.ofMinutes(30), RUN)));
    }

    @Test
    void typedByHandItIsTheNextOne() {
        run("skip", "nightly-restart");
        verify(executor).execute(eq(ScheduleActions.SKIP), any(), eq(new SkipInput(1, "Nightly restart", null)));

        run("postpone", "nightly-restart", "1h", "@99999999999999999999");
        verify(executor).execute(eq(ScheduleActions.POSTPONE), any(), eq(new PostponeInput(1, "Nightly restart", Duration.ofHours(1), null)));
    }

    /** The console right after the start: the tasks are read from the database first. */
    @Test
    void aTaskThatIsNotReadYetIsNotSaidToBeMissing() {
        ScheduleTexts texts = new ScheduleTexts(RealMessages.load("en_US"), server.kinds, () -> "en_US");
        ScheduleService starting = new ScheduleService(repository, server.kinds, server.operations.host, server.network,
                INLINE, clock, () -> BERLIN, LOGGER);
        command = new ScheduleCommand(starting, texts, null);

        assertTrue(run("info", "nightly-restart").contains("still being loaded"));
        starting.reload().join();
        assertTrue(run("info", "weekly-restart").contains("no task"));
    }

    /** @return what the console reads */
    private String run(String... args) {
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
            command.execute(new CommandInvocation(console, Actor.console(), "admin schedule", List.of(args),
                    new CommandInvocation.CommandEnvironment(RealMessages.load("en_US"), executor, INLINE, LOGGER)));
        }
        return mockingDetails(console).getInvocations().stream().flatMap(call -> Stream.of(call.getArguments()))
                .filter(Component.class::isInstance).map(Component.class::cast)
                .map(PlainTextComponentSerializer.plainText()::serialize).collect(Collectors.joining("\n"));
    }
}
