package dev.universaladmin.settings;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.List;
import java.util.logging.Logger;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

class SetSettingActionTest {

    private final YamlConfiguration config = new YamlConfiguration();

    /** The menu and the command live in that module - after the next restart there would be no way back in the game. */
    @Test
    void theSettingsCannotSwitchThemselvesOff() {
        ActionResult<SettingChange> result = set("modules.settings", " FALSE ");

        assertEquals("settings.action.locks-out", assertInstanceOf(ActionResult.Failure.class, result).messageKey().value());
        assertTrue(!config.isSet("modules.settings"));
    }

    @Test
    void whatIsOffInTheFileCanBeSwitchedOnAgain() {
        config.set("modules.settings", false);

        assertInstanceOf(ActionResult.Success.class, set("modules.settings", "true"));
        assertEquals(true, config.get("modules.settings"));
        assertInstanceOf(ActionResult.Success.class, set("modules.settings", null));
        assertInstanceOf(ActionResult.Success.class, set("modules.nick", "false"));
    }

    /** The chat says what was changed the way the menu does, not as paths and values of a file. */
    @Test
    void theAnswerIsWordsInsteadOfAPath() {
        ActionResult.Success<SettingChange> off = assertInstanceOf(ActionResult.Success.class, set("gui.confirmations", "false"));
        assertEquals("settings.changed", off.messageKey().value());
        assertEquals(List.of(MessageKey.of("settings.entry.gui.confirmations.name"), MessageKey.of("settings.value.on"),
                MessageKey.of("settings.value.off")), off.messageArgs());

        ActionResult.Success<SettingChange> language = assertInstanceOf(ActionResult.Success.class, set("general.language", "de_DE"));
        assertEquals(List.of(MessageKey.of("settings.entry.general.language.name"), "English", "Deutsch"), language.messageArgs());

        ActionResult.Success<SettingChange> same = assertInstanceOf(ActionResult.Success.class, set("gui.status-line", "true"));
        assertEquals("settings.unchanged", same.messageKey().value());
    }

    private ActionResult<SettingChange> set(String path, String value) {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        YamlSettingsService settings = new YamlSettingsService(registry, () -> config, Logger.getAnonymousLogger());
        return new SetSettingAction(settings, registry, new ImmediateScheduler(), RealMessages.load("en_US"))
                .execute(new ActionContext(Actor.console(), Source.COMMAND), new SetSettingAction.Input(path, value)).join();
    }
}
