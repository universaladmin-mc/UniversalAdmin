package dev.universaladmin.modules.moderation.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.status.MuteKind;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class PunishAnswerTest {

    private static final List<String> REASONS = List.of("Insults", "Spam");
    private static final List<String> DURATIONS = PunishForm.durations(List.of("30m", "7d", "permanent"), true);

    @Test
    void whatIsChosen() {
        assertEquals(new PunishAnswer("Spam", Duration.ofDays(7), MuteKind.FULL), answer(Map.of("reason", "1", "duration", "1")));
        assertEquals(new PunishAnswer("Insults", null, MuteKind.VOICE), answer(Map.of("reason", "0", "duration", "2", "kind", "VOICE")));
    }

    @Test
    void somethingTypedWins() {
        assertEquals(new PunishAnswer("flew over the wall", Duration.ofHours(36), MuteKind.FULL),
                answer(Map.of("reason", "1", "own_reason", " flew over the wall ", "duration", "1", "own_duration", "1d12h")));
    }

    /** Sending the form as it opens punishes nobody. */
    @Test
    void nothingIsChosenBeforehand() {
        assertEquals("moderation.gui.form.no-reason", problem(Map.of("reason", "none", "duration", "none")));
        assertEquals("moderation.gui.form.no-duration", problem(Map.of("reason", "1", "duration", "none")));
    }

    @Test
    void aTypoIsNamed() {
        PunishAnswer.Read read = PunishAnswer.read(GuiForm.Response.of(Map.of("own_reason", "x", "own_duration", "tomorrow")), REASONS, DURATIONS, true);
        assertEquals("moderation.gui.form.not-a-duration", read.problem().value());
        assertEquals(List.of("tomorrow"), read.args());
    }

    @Test
    void whoMayOnlyPunishForAWhileCannotTypePermanent() {
        List<String> durations = PunishForm.durations(List.of("30m", "permanent"), false);
        assertEquals(List.of("30m"), durations);
        assertEquals("moderation.gui.form.not-for-ever", PunishAnswer.read(
                GuiForm.Response.of(Map.of("reason", "0", "own_duration", "permanent")), REASONS, durations, false).problem().value());
    }

    /** A warning - and a mute by somebody who may only mute for ever - has no duration to choose. */
    @Test
    void withoutDurationsItIsForEver() {
        PunishAnswer.Read read = PunishAnswer.read(GuiForm.Response.of(Map.of("reason", "0")), REASONS, List.of(), true);
        assertNull(read.problem());
        assertNull(read.answer().lasts());
    }

    private static PunishAnswer answer(Map<String, ?> typed) {
        PunishAnswer.Read read = PunishAnswer.read(GuiForm.Response.of(typed), REASONS, DURATIONS, true);
        assertNull(read.problem());
        return read.answer();
    }

    private static String problem(Map<String, ?> typed) {
        return PunishAnswer.read(GuiForm.Response.of(typed), REASONS, DURATIONS, true).problem().value();
    }
}
