package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.universaladmin.core.NickedPlayer;
import dev.universaladmin.core.PlayerRef;
import java.util.List;
import org.bukkit.entity.Player;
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

            assertEquals(NickedPlayer.NICK, calledTo(server.aide, null, kick));
            assertEquals(NickedPlayer.REAL, calledTo(server.lead, null, kick));
            assertEquals(NickedPlayer.REAL, calledTo(server.aide, server.byRealName(), kick));

            Punishment address = Punishment.issue(PunishmentType.IP_BAN, server.id, "203.0.113.7", "203.0.113.7", null, "Import", "Bots", null);
            assertSame(address, ModerationFormat.asKnown(address, server.aide, null), "nobody is called like that");
        }
    }

    private static String calledTo(Player reader, PlayerRef asked, Punishment punishment) {
        return ModerationFormat.targetName(ModerationFormat.asKnown(punishment, reader, asked), false, null);
    }
}
