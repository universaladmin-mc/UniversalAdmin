package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.universaladmin.core.NickedPlayer;
import java.util.List;
import org.junit.jupiter.api.Test;

class ModerationFormatTest {

    /** /tempban Steve permanent is refused - so it must not be offered. */
    @Test
    void aTemporaryPunishmentIsNotOfferedForever() {
        assertEquals(List.of("10m", "30d", "a week"),
                ModerationFormat.temporary(List.of("10m", "30d", "permanent", "Perm", "a week")));
    }

    @Test
    void whoWasPunishedIsWhatTheReaderMayKnow() {
        try (NickedPlayer server = new NickedPlayer()) {
            Punishment kick = Punishment.kick(server.id, NickedPlayer.REAL, null, "Admin", "X-ray", null);

            assertEquals(NickedPlayer.NICK, ModerationFormat.targetName(kick, server.aide, null, false, null));
            assertEquals(NickedPlayer.REAL, ModerationFormat.targetName(kick, server.lead, null, false, null));
            assertEquals(NickedPlayer.REAL, ModerationFormat.targetName(kick, server.aide, server.byRealName(), false, null));
        }
    }
}
