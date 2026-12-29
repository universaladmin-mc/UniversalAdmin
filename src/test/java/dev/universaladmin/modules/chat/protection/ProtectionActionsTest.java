package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.protection.action.ProtectionActions;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingKey;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class ProtectionActionsTest {

    private static final MessageKey SUBJECT = ProtectionTexts.nameKey(ProtectionRule.CAPS);

    private final ProtectionFixture fixture = new ProtectionFixture();

    private ActionResult<List<SettingChange>> change(Map<SettingKey<?>, String> values) {
        return new ProtectionActions.ChangeSettings(fixture.settings, ProtectionFixture.IMMEDIATE)
                .execute(null, new ProtectionActions.Change(SUBJECT, values)).join();
    }

    private static FailureReason reason(ActionResult<?> result) {
        return assertInstanceOf(ActionResult.Failure.class, result).reason();
    }

    @Test
    void writesOnlyWhatIsDifferent() {
        var result = change(Map.of(ProtectionSettings.CAPS_PERCENT, "90", ProtectionSettings.CAPS_MIN_LETTERS, "10"));

        List<SettingChange> changes = ((ActionResult.Success<List<SettingChange>>) result).value();
        assertEquals(List.of("70 90"), changes.stream().map(change -> change.oldValue() + " " + change.newValue()).toList());
        assertEquals(90, fixture.settings.get(ProtectionSettings.CAPS_PERCENT));
    }

    @Test
    void oneInvalidValueChangesNothing() {
        SettingKey<Reaction> reaction = ProtectionSettings.of(ProtectionRule.FLOOD).reaction();

        assertEquals(FailureReason.VALIDATION, reason(change(Map.of(ProtectionSettings.FLOOD_MESSAGES, "9", ProtectionSettings.FLOOD_WITHIN, "soon"))));
        assertEquals(FailureReason.VALIDATION, reason(change(Map.of(ProtectionSettings.FLOOD_MESSAGES, "9", reaction, "replace"))));
        assertEquals(5, fixture.settings.get(ProtectionSettings.FLOOD_MESSAGES));
    }

    @Test
    void confirmingAFormWithoutAChangeIsNoChange() {
        assertEquals(FailureReason.CONFLICT, reason(change(Map.of(ProtectionSettings.CAPS_PERCENT, "70"))));
    }

    @Test
    void theMainSwitchSaysWhatItDid() {
        var action = new ProtectionActions.ChangeSettings(fixture.with("enabled", false).settings, ProtectionFixture.IMMEDIATE);

        var on = (ActionResult.Success<List<SettingChange>>) action.execute(null, ProtectionActions.Change.mainSwitch(true)).join();
        assertEquals("chat.protection.switched-on", on.messageKey().value());
        assertTrue(fixture.settings.get(ProtectionSettings.ENABLED));

        var off = (ActionResult.Success<List<SettingChange>>) action.execute(null, ProtectionActions.Change.mainSwitch(false)).join();
        assertEquals("chat.protection.switched-off", off.messageKey().value());
    }

    @Test
    void settingsOfOtherModulesStayOutOfReach() {
        assertEquals(FailureReason.NOT_PERMITTED, reason(change(Map.of(SettingKey.of("core", "database.host"), "example.com"))));
    }

    @Test
    void wordsAreAddedOnceAndRemoved(@TempDir Path dir) {
        BlockedWordsFile words = new BlockedWordsFile(dir.resolve(BlockedWordsFile.FILE_NAME), Logger.getAnonymousLogger(), entry -> { });
        var add = new ProtectionActions.AddWord(words, ProtectionFixture.IMMEDIATE);
        var remove = new ProtectionActions.RemoveWord(words, ProtectionFixture.IMMEDIATE);

        assertTrue(add.execute(null, " badword ").join() instanceof ActionResult.Success);
        assertEquals(List.of("badword"), words.entries());
        assertEquals(FailureReason.CONFLICT, reason(add.execute(null, "badword").join()));
        assertEquals(FailureReason.VALIDATION, reason(add.execute(null, "regex:(").join()));
        assertTrue(remove.execute(null, "BADWORD").join() instanceof ActionResult.Success);
        assertEquals(FailureReason.NOT_FOUND, reason(remove.execute(null, "badword").join()));
    }
}
