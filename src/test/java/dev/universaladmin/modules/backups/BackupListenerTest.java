package dev.universaladmin.modules.backups;

import static dev.universaladmin.modules.backups.Items.item;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.damage.DamageSource;
import org.bukkit.entity.Player;
import org.bukkit.event.entity.PlayerDeathEvent;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** What becomes of a death that other plugins have a say in. */
class BackupListenerTest {

    private final BackupTaker taker = mock(BackupTaker.class);
    private final BackupListener listener = new BackupListener(taker, mock(RestoreService.class));
    private final Player steve = mock(Player.class);
    private final PlayerDeathEvent event = mock(PlayerDeathEvent.class);

    @BeforeEach
    void steveDies() {
        InventoryCapture capture = Captures.of(BackupCause.DEATH, item("sword", 1));
        ItemStack drop = mock(ItemStack.class);
        DamageSource fall = mock(DamageSource.class);
        when(steve.getUniqueId()).thenReturn(Captures.STEVE);
        when(event.getEntity()).thenReturn(steve);
        when(event.getDamageSource()).thenReturn(fall);
        when(event.deathMessage()).thenReturn(Component.text("Steve fell"));
        when(event.getDrops()).thenReturn(List.of(drop));
        when(taker.copy(steve, BackupCause.DEATH, null)).thenReturn(Optional.of(capture));
    }

    private BackupSummary.Death stored() {
        listener.onDying(event);
        verify(taker, never()).store(any());
        listener.onDeath(event);
        ArgumentCaptor<InventoryCapture> stored = ArgumentCaptor.forClass(InventoryCapture.class);
        verify(taker).store(stored.capture());
        return stored.getValue().death();
    }

    @Test
    void aDeathIsStoredWithItsMessageOnceItIsCertain() {
        BackupSummary.Death death = stored();

        assertEquals("Steve fell", death.message());
        assertNull(death.killer());
        assertEquals(DeathDrops.DROPPED, death.drops());
    }

    @Test
    void aCancelledDeathIsNoDeath() {
        listener.onDying(event);
        when(event.isCancelled()).thenReturn(true);
        listener.onDeath(event);

        verify(taker, never()).store(any());
    }

    @Test
    void aKeptInventoryIsMarkedSoItIsNotGivenOutTwice() {
        when(event.getKeepInventory()).thenReturn(true);

        assertEquals(DeathDrops.KEPT, stored().drops());
    }

    @Test
    void dropsAnotherPluginTookAreMarkedToo() {
        when(event.getDrops()).thenReturn(List.of());

        assertEquals(DeathDrops.TAKEN, stored().drops());
    }
}
