package dev.universaladmin.modules.moderation.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.gui.PlayerRecord;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.status.MuteKind;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

/** What stands behind a player's name on the profile and in the reports. */
class PunishmentRecordTest {

    private final MessageService english = RealMessages.load("en_US");
    private final MessageService german = RealMessages.load("de_DE");
    private final Instant now = Instant.now();

    private final Punishment muted = punishment(PunishmentType.TEMP_MUTE, Duration.ofHours(54));
    private final Punishment warned = punishment(PunishmentType.WARN, null);

    @Test
    void theHardestOneIsNamed() {
        assertEquals("muted, 2d 6h left", text(List.of(warned, muted), english));
        assertEquals("stumm, noch 2 T 6 Std", text(List.of(warned, muted), german));
        assertEquals("banned for good", text(List.of(muted, punishment(PunishmentType.BAN, null)), english));
        assertEquals("frozen", text(List.of(warned, punishment(PunishmentType.FREEZE, null)), english));
    }

    @Test
    void withTwoBansTheOneThatLastsLongerCounts() {
        Punishment week = punishment(PunishmentType.TEMP_BAN, Duration.ofDays(7));
        Punishment day = punishment(PunishmentType.TEMP_BAN, Duration.ofDays(1));
        assertEquals("banned, 7d left", text(List.of(day, week), english));
        assertEquals("banned for good", text(List.of(punishment(PunishmentType.IP_BAN, null), week), english));
    }

    @Test
    void warningsLimitNothing() {
        PlayerRecord.Standing warnings = PunishmentRecord.standing(List.of(warned, warned), english, now);
        assertEquals("2 warnings", plain(warnings));
        assertFalse(warnings.inForce());
        assertEquals("one warning", text(List.of(warned), english));
        assertEquals("clean", text(List.of(), english));
        assertTrue(PunishmentRecord.standing(List.of(muted), english, now).inForce());
    }

    /** A tooltip does not scroll: with fifty warnings the end of it was below the screen, and the ban among them. */
    @Test
    void theTooltipNamesFiveAndCountsTheRest() {
        List<Punishment> many = new ArrayList<>(Collections.nCopies(48, warned));
        many.add(punishment(PunishmentType.TEMP_BAN, Duration.ofDays(1)));

        List<String> lines = PunishmentRecord.standing(many, english, now).lines().stream()
                .map(PlainTextComponentSerializer.plainText()::serialize).toList();

        assertEquals(6, lines.size(), lines.toString());
        assertTrue(lines.getFirst().contains("1 day"), lines.toString());
        assertEquals("and 44 more", lines.getLast());
        assertEquals(5, PunishmentRecord.standing(many.subList(0, 5), english, now).lines().size());
    }

    private String text(List<Punishment> inForce, MessageService messages) {
        return plain(PunishmentRecord.standing(inForce, messages, now));
    }

    private static String plain(PlayerRecord.Standing standing) {
        return PlainTextComponentSerializer.plainText().serialize(standing.text());
    }

    private Punishment punishment(PunishmentType type, Duration lasts) {
        return new Punishment(7, type, UUID.randomUUID(), "Ben", null, UUID.randomUUID(), "Mia", "spam", now,
                lasts == null ? null : now.plus(lasts), true, null, null, Map.of(), null, MuteKind.FULL);
    }
}
