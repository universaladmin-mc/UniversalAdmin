package dev.universaladmin.modules.moderation.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentState;
import dev.universaladmin.modules.moderation.PunishmentType;
import dev.universaladmin.status.MuteKind;
import java.time.Duration;
import java.time.Instant;
import java.util.UUID;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.junit.jupiter.api.Test;

class PunishmentTextsTest {

    private final MessageService english = RealMessages.load("en_US");
    private final MessageService german = RealMessages.load("de_DE");
    private final Instant now = Instant.now();

    @Test
    void theNameSaysHowLong() {
        assertEquals("Ban for 7 days", PunishmentTexts.name(punishment(PunishmentType.TEMP_BAN, Duration.ofDays(7), MuteKind.FULL), english));
        assertEquals("Bann, dauerhaft", PunishmentTexts.name(punishment(PunishmentType.BAN, null, MuteKind.FULL), german));
        assertEquals("Stummschaltung für 1 Stunde (nur Chat)",
                PunishmentTexts.name(punishment(PunishmentType.TEMP_MUTE, Duration.ofHours(1), MuteKind.CHAT), german));
        assertEquals("Warning", PunishmentTexts.name(punishment(PunishmentType.WARN, null, MuteKind.FULL), english));
    }

    @Test
    void liftedAndExpiredAreNotTheSame() {
        Punishment ban = punishment(PunishmentType.TEMP_BAN, Duration.ofDays(7), MuteKind.FULL);
        assertEquals("In force, 7 days left", state(ban, now, english));
        assertEquals(PunishmentState.EXPIRED, PunishmentState.of(ban, now.plus(Duration.ofDays(8))));
        assertEquals(PunishmentState.LIFTED, PunishmentState.of(ban.revoke(now, "Mia"), now));
        // Lifted stays lifted when its time would have been up as well.
        assertEquals(PunishmentState.LIFTED, PunishmentState.of(ban.revoke(now, "Mia"), now.plus(Duration.ofDays(8))));
        assertEquals("Lifted by Mia,", state(ban.revoke(now, "Mia"), now, english).substring(0, 14));
        Punishment warning = punishment(PunishmentType.WARN, null, MuteKind.FULL);
        assertEquals("Zählt", state(warning, now, german));
        assertEquals("Zurückgenommen von Mia", state(warning.revoke(now, "Mia"), now, german).split(",")[0]);
    }

    /** A kick is over at once: neither "expired" nor "inactive" says anything about it. */
    @Test
    void aKickHasNoState() {
        assertEquals("", state(Punishment.kick(UUID.randomUUID(), "Ben", null, "Console", "spam", null), now, english));
    }

    private Punishment punishment(PunishmentType type, Duration lasts, MuteKind kind) {
        Instant createdAt = now.plusMillis(20);
        return new Punishment(7, type, UUID.randomUUID(), "Ben", null, UUID.randomUUID(), "Mia", "spam", createdAt,
                lasts == null ? null : now.plus(lasts), true, null, null, java.util.Map.of(), null, kind);
    }

    private static String state(Punishment punishment, Instant now, MessageService messages) {
        return PlainTextComponentSerializer.plainText().serialize(PunishmentTexts.state(punishment, messages, now));
    }
}
