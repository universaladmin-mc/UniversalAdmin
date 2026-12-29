package dev.universaladmin.modules.settings.command;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.modules.settings.gui.SettingsGuiContext;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class SettingsCommandTest {

    @Test
    void aSettingIsExplainedInTheLanguage() {
        MessageService german = RealMessages.load("de_DE");
        MessageKey description = MessageKey.of("settings.entry.audit.enabled.description");
        assertTrue(german.has(description));

        String answer = answer(german, "get", "audit.enabled");

        assertTrue(answer.contains(german.get(description)), answer);
    }

    @Test
    void theDatabasePasswordIsNeverShown() {
        String answer = answer(RealMessages.load("en_US"), "get", CoreSettings.DATABASE_PASSWORD.configPath());

        assertTrue(answer.contains("config.yml"), answer);
        assertFalse(answer.contains("default"), answer);
    }

    @Test
    void theListSaysWhereASettingIsThatIsOnlyInTheFile() {
        String answer = answer(RealMessages.load("en_US"), "list", "database");

        assertTrue(answer.contains(CoreSettings.DATABASE_PASSWORD.configPath() + ": only in config.yml"), answer);
    }

    private static String answer(MessageService messages, String... args) {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        SettingsService settings = mock(SettingsService.class);
        when(settings.display(any())).thenReturn("******");
        ActionExecutor executor = mock(ActionExecutor.class);
        ImmediateScheduler scheduler = new ImmediateScheduler();
        SettingsCommand command = new SettingsCommand(
                new SettingsGuiContext(mock(GuiFramework.class), messages, scheduler, executor, settings, registry, mock(GuiRegistry.class),
                        new ModuleRegistry()), mock(GuiRegistry.class));
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);

        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            command.execute(new CommandInvocation(console, Actor.console(), "admin settings", List.of(args),
                    new CommandInvocation.CommandEnvironment(messages, executor, scheduler, Logger.getAnonymousLogger())));
        }

        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(console, atLeastOnce()).sendMessage(sent.capture());
        return sent.getAllValues().stream().map(PlainTextComponentSerializer.plainText()::serialize).collect(Collectors.joining("\n"));
    }
}
