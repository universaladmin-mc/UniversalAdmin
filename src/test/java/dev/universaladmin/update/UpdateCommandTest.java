package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.doAnswer;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.Actor;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.command.builtin.UpdateCommand;
import dev.universaladmin.localization.RealMessages;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** {@code /admin update} from the console, through the real actions. */
class UpdateCommandTest {

    private final UpdateBench bench = new UpdateBench("2.6.0").extension("Tab", "2.0.0", "2.1.0").extension("Vault", "2.0.0", "2.0.0");
    private final ActionRegistry actions = new ActionRegistry();
    private final UpdateCommand command = new UpdateCommand(bench.shown, new UpdateTexts(new RestartOptions(actions, new CommandRegistry())));

    UpdateCommandTest() {
        actions.register(ActionDefinition.builder(bench.check).permission(CorePermissions.UPDATE_APPLY).notAudited().build());
        actions.register(ActionDefinition.builder(bench.apply).permission(CorePermissions.UPDATE_APPLY).notAudited().build());
    }

    @Test
    void showsFirstAndInstallsAfterTheConfirmation() {
        List<String> list = type();

        assertTrue(bench.downloaded.isEmpty());
        assertTrue(list.contains("Install all: /admin update confirm"), list::toString);

        List<String> installed = type("confirm", "Tab");

        assertEquals(List.of("Tab 2.1.0"), bench.downloaded);
        assertTrue(installed.contains("● Tab 2.1.0 is downloaded."), installed::toString);
    }

    @Test
    void aConfirmationWithoutALookShowsTheListInstead() {
        List<String> answer = type("confirm");

        assertTrue(bench.downloaded.isEmpty());
        assertTrue(answer.stream().anyMatch(line -> line.contains("nothing was installed")), answer::toString);
        assertTrue(answer.contains("Install all: /admin update confirm"), answer::toString);

        type("confirm");
        assertEquals(List.of("UniversalAdmin 2.6.0", "Tab 2.1.0"), bench.downloaded);
    }

    @Test
    void aNewerReleaseMeanwhileShowsTheNewList() {
        type();
        bench.release("Tab", "2.2.0");

        List<String> answer = type("confirm");

        assertTrue(bench.downloaded.isEmpty());
        assertTrue(answer.stream().anyMatch(line -> line.contains("There is another release of Tab by now, 2.2.0")), answer::toString);
        assertTrue(answer.contains("● Tab 2.0.0 → 2.2.0"), answer::toString);
    }

    @Test
    void tabCompletesWhatTheListOffers() {
        assertEquals(List.of("confirm"), complete(""));
        assertEquals(List.of(), complete("confirm", ""), "nothing was shown yet");

        type();

        assertEquals(List.of("UniversalAdmin", "Tab"), complete("confirm", ""));
        assertEquals(List.of(), complete("other", ""));
        bench.later(Duration.ofMinutes(11));
        assertEquals(List.of(), complete("confirm", ""));
    }

    private List<String> complete(String... args) {
        return command.complete(invocation(mock(ConsoleCommandSender.class), args));
    }

    /** @return everything the console reads */
    private List<String> type(String... args) {
        List<String> lines = new ArrayList<>();
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        doAnswer(call -> lines.add(PlainTextComponentSerializer.plainText().serialize(call.<Component>getArgument(0))))
                .when(console).sendMessage(any(Component.class));
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            command.execute(invocation(console, args));
        }
        return lines;
    }

    private CommandInvocation invocation(ConsoleCommandSender console, String... args) {
        return new CommandInvocation(console, Actor.console(), "admin update", List.of(args), new CommandInvocation.CommandEnvironment(
                RealMessages.load("en_US"), new ActionExecutor(actions, mock(AuditService.class), UpdateBench.LOGGER), bench.scheduler,
                UpdateBench.LOGGER));
    }
}
