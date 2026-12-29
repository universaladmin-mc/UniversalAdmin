package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Vanish, godmode and staff mode end with the permission for them - and only then. */
class StaffPermissionGuardTest {

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final PersistentDataContainer data = mock(PersistentDataContainer.class);
    private final Set<String> permissions = new HashSet<>();
    private final StaffModeService staffMode = mock(StaffModeService.class);
    private final VanishService vanish = mock(VanishService.class);
    private final GodmodeState godmode = new GodmodeState();
    private final StaffPermissionGuard guard =
            new StaffPermissionGuard(staffMode, vanish, godmode, (MessageService) (key, args) -> key.value());
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.getPersistentDataContainer()).thenReturn(data);
        when(player.hasPermission(anyString())).thenAnswer(call -> permissions.contains(call.<String>getArgument(0)));
        when(staffMode.exit(player)).thenReturn(CompletableFuture.completedFuture(StaffModeService.ExitOutcome.RESTORED));
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void vanishAndGodmodeEndWithThePermission() {
        when(vanish.isVanished(id)).thenReturn(true);
        godmode.setEnabled(id, true);
        permissions.add(ModerationPermissions.VANISH.value());
        permissions.add(ModerationPermissions.GODMODE.value());

        guard.run();
        verify(vanish, never()).apply(player, false);
        assertTrue(godmode.isEnabled(id));

        permissions.clear();
        guard.run();
        verify(vanish).apply(player, false);
        assertFalse(godmode.isEnabled(id));
        verify(player).setInvulnerable(false);
        verify(data).remove(GodmodeMarker.KEY);
    }

    /** Staff mode brings its own vanish and godmode - staff may have neither permission. */
    @Test
    void staffModeCountsAsOne() {
        when(staffMode.isActive(id)).thenReturn(true);
        when(vanish.isVanished(id)).thenReturn(true);
        godmode.setEnabled(id, true);
        permissions.add(ModerationPermissions.STAFFMODE.value());

        guard.run();
        verify(vanish, never()).apply(player, false);
        verify(staffMode, never()).exit(player);
        assertTrue(godmode.isEnabled(id));

        permissions.clear();
        guard.run();
        verify(staffMode).exit(player);
    }
}
