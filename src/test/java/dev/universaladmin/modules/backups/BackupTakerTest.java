package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import dev.universaladmin.backup.InventoryBackups;
import java.time.Duration;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class BackupTakerTest {

    private final BackupService backups = mock(BackupService.class);
    private final BukkitPlayerInventories players = mock(BukkitPlayerInventories.class);
    private final Player steve = mock(Player.class);
    private final Logger logger = Logger.getLogger("BackupTakerTest");
    private final BackupTaker taker = new BackupTaker(backups, players, () -> Duration.ZERO, logger);

    @BeforeEach
    void everythingIsSwitchedOn() {
        logger.setLevel(Level.OFF);
        when(backups.wanted(any())).thenReturn(true);
    }

    @Test
    void whoeverEmptiesAnInventoryGetsItStoredFirst() {
        InventoryCapture capture = Captures.of(BackupCause.CLEAR, item("sword", 1));
        when(players.capture(steve, BackupCause.CLEAR, "Admin")).thenReturn(Optional.of(capture));

        taker.beforeChange(steve, InventoryBackups.Reason.CLEAR, "Admin");

        verify(backups).save(capture);
    }

    @Test
    void aFailingBackupDoesNotStopStaffModeOrClearing() {
        when(players.capture(steve, BackupCause.STAFF_MODE, null)).thenThrow(new IllegalStateException("a plugin's broken item"));

        assertDoesNotThrow(() -> taker.beforeChange(steve, InventoryBackups.Reason.STAFF_MODE, null));
    }

    @Test
    void aCauseThatIsSwitchedOffDoesNotEvenCopyTheItems() {
        when(backups.wanted(BackupCause.JOIN)).thenReturn(false);

        taker.take(steve, BackupCause.JOIN, null);

        verifyNoInteractions(players);
    }

    @Test
    void leavingOnTheDeathScreenIsNotAnotherBackup() {
        when(steve.isDead()).thenReturn(true);

        taker.take(steve, BackupCause.QUIT, null);

        verify(backups, never()).save(any());
        verifyNoInteractions(players);
    }
}
