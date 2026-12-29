package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.time.DurationParseException;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.status.MuteKind;
import java.time.Duration;
import java.util.List;
import java.util.Optional;

/**
 * What somebody filled in a {@link PunishForm}. Something typed wins over
 * what is chosen above it; nothing chosen and nothing typed is no answer -
 * the form then comes back and says what is missing.
 *
 * @param lasts {@code null} for ever, and for what has no duration
 */
record PunishAnswer(String reason, Duration lasts, MuteKind muteKind) {

    static final String REASON = "reason";
    static final String OWN_REASON = "own_reason";
    static final String DURATION = "duration";
    static final String OWN_DURATION = "own_duration";
    static final String KIND = "kind";
    /** The choice a list starts with. */
    static final String NOTHING_CHOSEN = "none";
    static final String FOR_EVER = "permanent";

    /** Either an answer or what is wrong with it. */
    record Read(PunishAnswer answer, MessageKey problem, List<Object> args) {

        private static Read problem(String key, Object... args) {
            return new Read(null, MessageKey.of(key), List.of(args));
        }
    }

    /**
     * @param reasons   the reasons offered, in the order of the form
     * @param durations the durations offered, empty if the viewer may only punish for ever (or it has no duration)
     * @param forEver   whether the viewer may punish without an end
     */
    static Read read(GuiForm.Response response, List<String> reasons, List<String> durations, boolean forEver) {
        String reason = Optional.ofNullable(response.textOrNull(OWN_REASON)).orElseGet(() -> chosen(reasons, response.choice(REASON)));
        if (reason == null) {
            return Read.problem("moderation.gui.form.no-reason");
        }
        MuteKind muteKind = response.choice(KIND).isEmpty() ? MuteKind.FULL : MuteKind.valueOf(response.choice(KIND));
        if (durations.isEmpty()) {
            return new Read(new PunishAnswer(reason, null, muteKind), null, List.of());
        }
        String duration = Optional.ofNullable(response.textOrNull(OWN_DURATION)).orElseGet(() -> chosen(durations, response.choice(DURATION)));
        if (duration == null) {
            return Read.problem("moderation.gui.form.no-duration");
        }
        try {
            Optional<Duration> lasts = DurationParser.parse(duration);
            return lasts.isEmpty() && !forEver ? Read.problem("moderation.gui.form.not-for-ever")
                    : new Read(new PunishAnswer(reason, lasts.orElse(null), muteKind), null, List.of());
        } catch (DurationParseException e) {
            return Read.problem("moderation.gui.form.not-a-duration", duration);
        }
    }

    /** What the choice {@code id} stands for: its position in {@code offered}. {@code null} for "please choose". */
    static String chosen(List<String> offered, String id) {
        try {
            int index = Integer.parseInt(id);
            return index >= 0 && index < offered.size() ? offered.get(index) : null;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
