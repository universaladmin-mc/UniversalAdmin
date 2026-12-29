package dev.universaladmin.modules.settings.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingTexts;
import org.junit.jupiter.api.Test;

/** One click used to move the server to an empty database, without a word. */
class SettingWarningsTest {

    private final MessageService german = RealMessages.load("de_DE");

    @Test
    void anotherDatabaseIsAskedForAndSaysThatItIsEmpty() {
        assertTrue(SettingWarnings.before(german, CoreSettings.DATABASE_TYPE.configPath(), "mysql").orElseThrow().contains("fängt leer an"));
        assertTrue(SettingWarnings.before(german, CoreSettings.DATABASE_TYPE.configPath(), null).isPresent(), "going back to the default is the same step");
    }

    @Test
    void theAuditLogIsOnlyAskedForWhenItIsSwitchedOff() {
        assertTrue(SettingWarnings.before(german, CoreSettings.AUDIT_ENABLED.configPath(), "false").isPresent());
        assertFalse(SettingWarnings.before(german, CoreSettings.AUDIT_ENABLED.configPath(), "true").isPresent());
    }

    @Test
    void everyFeatureSaysWhatIsGoneWithoutIt() {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        for (String language : new String[] {"en_US", "de_DE"}) {
            MessageService messages = RealMessages.load(language);
            for (SettingDefinition<?> definition : registry.all()) {
                String path = definition.key().configPath();
                if (path.startsWith("modules.")) {
                    assertEquals(SettingTexts.description(messages, definition),
                            SettingWarnings.before(messages, path, "false").orElseThrow(), path);
                    assertFalse(SettingWarnings.before(messages, path, "true").isPresent(), path);
                }
            }
        }
    }

    @Test
    void anOrdinarySettingIsChangedWithOneClick() {
        assertFalse(SettingWarnings.before(german, CoreSettings.GUI_STATUS_LINE.configPath(), "false").isPresent());
    }
}
