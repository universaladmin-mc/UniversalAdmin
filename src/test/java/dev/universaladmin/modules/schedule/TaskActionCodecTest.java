package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.universaladmin.localization.MessageKey;
import java.time.Duration;
import java.util.List;
import org.bukkit.Difficulty;
import org.junit.jupiter.api.Test;

class TaskActionCodecTest {

    @Test
    void everyActionSurvivesBeingStored() {
        List<TaskAction> actions = List.of(
                new TaskAction.Announcement(TaskAction.Channel.TITLE, List.of("<red>Hi | \"you\"", "Grüße"), TaskAction.Order.RANDOM, 5,
                        "block.note_block.bell"),
                new TaskAction.Announcement(TaskAction.Channel.CHAT, List.of("a"), TaskAction.Order.IN_TURN, 1, null),
                new TaskAction.Shutdown(true, List.of(900, 60)), new TaskAction.Shutdown(false, List.of()),
                new TaskAction.Maintenance(true, true, "Backup"), new TaskAction.Maintenance(false, false, null),
                new TaskAction.ClearChat(),
                new TaskAction.ClearEntities(TaskAction.EntityGroup.HOSTILE, "world_nether", 30),
                new TaskAction.ClearEntities(TaskAction.EntityGroup.ITEMS, null, 0),
                new TaskAction.WorldSettings("world", 1000L, TaskAction.Weather.THUNDER, Difficulty.PEACEFUL),
                new TaskAction.WorldSettings(null, null, null, Difficulty.HARD),
                new TaskAction.Commands(List.of("say hello", "save-all")));

        for (TaskAction action : actions) {
            assertEquals(action, TaskActionCodec.decode(action.kind(), TaskActionCodec.encode(action)));
        }
    }

    @Test
    void somethingElseIsRefused() {
        assertThrows(IllegalArgumentException.class, () -> TaskActionCodec.decode(TaskKind.RESTART, "{}"));
        assertThrows(IllegalArgumentException.class, () -> TaskActionCodec.decode(TaskKind.COMMANDS, "not json"));
        assertThrows(IllegalArgumentException.class, () -> TaskActionCodec.decode(TaskKind.CLEAR_ENTITIES, "{\"group\":\"players\",\"warn-seconds\":1}"));
    }

    @Test
    void theCountdownIsAsLongAsTheFirstWarning() {
        TaskAction.Shutdown restart = new TaskAction.Shutdown(true, List.of(10, 900, 60, 900));

        assertEquals(List.of(900, 60, 10), restart.warnings());
        assertEquals(Duration.ofMinutes(15), restart.lead());
        assertEquals(Duration.ZERO, new TaskAction.Shutdown(true, List.of()).lead());
    }

    @Test
    void outcomesKeepTheirValuesAndTexts() {
        RunOutcome outcome = RunOutcome.done("schedule.result.announced-text", 12, MessageKey.of("schedule.all-worlds"), "x");

        RunOutcome stored = RunOutcome.decode(outcome.status(), outcome.encode());

        assertEquals(outcome, stored);
        assertEquals(List.of("12", MessageKey.of("schedule.all-worlds"), "x"), List.of(stored.messageArgs()));
        assertThrows(IllegalArgumentException.class, () -> RunOutcome.decode(RunOutcome.Status.DONE, "nonsense"));
    }
}
