package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.ranks.command.RanksCommand;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** After an update nobody would notice that operators are not protected, so the list of the staff says it. */
class OperatorsShownTest {

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void theListSaysHowToProtectThem(String language) {
        String shown = shown(language, false);

        assertTrue(shown.contains(line(language, "ranks.operators.unprotected")), shown);
        assertTrue(shown.contains("ranks.protect-operators: true"), shown);
        assertTrue(shown.contains("uarank.owner"), shown);
    }

    @ParameterizedTest
    @ValueSource(strings = {"en_US", "de_DE"})
    void theListSaysThatTheyAreProtected(String language) {
        String shown = shown(language, true);

        assertTrue(shown.contains(line(language, "ranks.operators.protected")), shown);
        assertEquals(-1, shown.indexOf("protect-operators"), shown);
    }

    private static String line(String language, String key) {
        return PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(
                RealMessages.load(language).get(MessageKey.of(key))));
    }

    private static String shown(String language, boolean areProtected) {
        FakeServer server = new FakeServer(null);
        StaffRepository repository = mock(StaffRepository.class);
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of()));
        StaffDirectory staff = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        staff.load();
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(RanksSettings.PROTECT_OPERATORS)).thenReturn(areProtected);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        CommandInvocation invocation = new CommandInvocation(console, Actor.console(), "admin ranks", List.of(),
                new CommandInvocation.CommandEnvironment(RealMessages.load(language), mock(ActionExecutor.class), new ImmediateScheduler(),
                        Logger.getAnonymousLogger()));
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            new RanksCommand(staff, server.network, settings).execute(invocation);
        }
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(console, atLeastOnce()).sendMessage(sent.capture());
        return String.join("\n", sent.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize).toList());
    }
}
