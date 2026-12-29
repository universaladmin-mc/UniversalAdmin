package dev.universaladmin.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/** What a task is stored as: its options, and how its last run went. */
class TaskOptionsTest {

    @Test
    void nothingAndEmptyAreTheSame() {
        TaskOptions options = TaskOptions.NONE.with("world", "nether").with("count", 5).with("kick", true).with("reason", null);

        assertEquals(new TaskOptions(Map.of("world", "nether", "count", "5", "kick", "true")), options);
        assertEquals(TaskOptions.NONE.with("count", 5).with("kick", true), options.with("world", ""));
        assertEquals("", options.text("reason"));
    }

    @Test
    void whatMakesNoSenseIsReadAsSomethingHarmless() {
        TaskOptions options = TaskOptions.NONE.with("count", "many").with("kick", "maybe").with("texts", "  one \n\n   \r\ntwo");

        assertEquals(3, options.number("count", 3));
        assertFalse(options.flag("kick"));
        assertEquals(List.of("one", "two"), options.lines("texts"));
        assertTrue(options.lines("nothing").isEmpty());
    }

    @Test
    void anOutcomeIsReadInTheLanguageOfWhoeverLooks() {
        MessageService messages = RealMessages.load("de_DE");
        TaskOutcome outcome = TaskOutcome.done(MessageKey.of("worlds.task.what"), 3, "nether");

        assertEquals(List.of("3", "nether"), outcome.args());
        assertEquals("Welt: 3 (nether)", outcome.text(messages));
        assertEquals("gone.with.its.extension", TaskOutcome.failed(MessageKey.of("gone.with.its.extension")).text(messages));
    }

    @Test
    void aFailedActionSaysWhyInItsOwnWords() {
        TaskOutcome done = TaskOutcome.done(MessageKey.of("test.done"));

        assertEquals(done, TaskOutcome.from(ActionResult.success("x"), value -> done));
        assertEquals(TaskOutcome.failed(MessageKey.of("test.no-world"), "nether"), TaskOutcome.from(
                ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("test.no-world"), "nether"), value -> done));
        assertEquals(TaskOutcome.failed(MessageKey.of("schedule.result.failed-with"), "disk full"),
                TaskOutcome.from(ActionResult.failure(FailureReason.INTERNAL_ERROR, "disk full"), value -> done));
    }
}
