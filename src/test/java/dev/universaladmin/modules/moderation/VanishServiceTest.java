package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingsService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.Bukkit;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Who sees a vanished player: everyone allowed to (universaladmin.bypass.vanish)
 * right away - also staff who were online before the vanish (#20) - nobody
 * else, and a permission given or taken counts without rejoining.
 */
class VanishServiceTest {

    private final Plugin plugin = mock(Plugin.class);
    private final VanishRuntimeState runtimeState = new VanishRuntimeState();
    private final VanishService service = new VanishService(mock(VanishRepository.class), runtimeState,
            VanishVisibilityPolicy.bypassPermissionOnly(), new CollisionState(), new StaffModeState(),
            mock(MessageService.class), mock(SettingsService.class), plugin);

    /** Which viewer sees the vanished player - what Paper tracks, kept by the mocks below. */
    private final Map<Player, Boolean> sees = new HashMap<>();
    private final Set<String> bypass = ConcurrentHashMap.newKeySet();

    private Player admin;
    private Player owner;
    private Player guest;
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        admin = player("Admin");
        owner = player("Owner");
        guest = player("Guest");
        bypass.add("Owner");
        doAnswer(invocation -> {
            boolean visible = invocation.getArgument(0);
            sees.replaceAll((viewer, seen) -> visible);
            return null;
        }).when(admin).setVisibleByDefault(Mockito.anyBoolean());
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(admin, owner, guest));
        bukkit.when(() -> Bukkit.getPlayer(admin.getUniqueId())).thenReturn(admin);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private Player player(String name) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.nameUUIDFromBytes(name.getBytes()));
        when(player.getName()).thenReturn(name);
        when(player.hasPermission(anyString())).thenAnswer(invocation ->
                bypass.contains(name) && invocation.getArgument(0).equals(ModerationPermissions.BYPASS_VANISH.value()));
        when(player.canSee(any(Player.class))).thenAnswer(invocation -> sees.getOrDefault(player, true));
        doAnswer(invocation -> sees.put(player, true)).when(player).showPlayer(eq(plugin), any(Player.class));
        doAnswer(invocation -> sees.put(player, false)).when(player).hidePlayer(eq(plugin), any(Player.class));
        sees.put(player, true);
        return player;
    }

    @Test
    void staffOnlineBeforeTheVanishSeeTheVanishedPlayer() {
        service.apply(admin, true);

        assertTrue(sees.get(owner), "the owner has universaladmin.bypass.vanish");
        assertFalse(sees.get(guest));
        verify(owner).listPlayer(admin);
        verify(guest, never()).showPlayer(plugin, admin);
    }

    @Test
    void mobsAlreadyChasingThePlayerGiveUp() {
        Mob chasing = mock(Mob.class);
        when(chasing.getTarget()).thenReturn(admin);
        Mob afterSomeoneElse = mock(Mob.class);
        when(afterSomeoneElse.getTarget()).thenReturn(guest);
        when(admin.getNearbyEntities(Mockito.anyDouble(), Mockito.anyDouble(), Mockito.anyDouble()))
                .thenReturn(List.of(chasing, afterSomeoneElse));

        service.apply(admin, true);

        verify(chasing).setTarget(null);
        verify(afterSomeoneElse, never()).setTarget(any());
    }

    @Test
    void endingVanishShowsEveryoneAgain() {
        service.apply(admin, true);
        service.apply(admin, false);

        assertTrue(sees.get(owner));
        assertTrue(sees.get(guest));
        verify(guest).listPlayer(admin);
    }

    @Test
    void aPermissionGivenOrTakenCountsWithoutRejoining() {
        service.apply(admin, true);
        assertFalse(sees.get(guest));

        bypass.add("Guest");
        bypass.remove("Owner");
        service.refreshViewers();

        assertTrue(sees.get(guest));
        assertFalse(sees.get(owner));
        verify(owner).unlistPlayer(admin);
    }

    @Test
    void aViewerAnotherPluginStillHidesIsNotListed() {
        // Another plugin hides the admin from the owner: showing does not make them visible.
        doAnswer(invocation -> null).when(owner).showPlayer(eq(plugin), any(Player.class));

        service.apply(admin, true);

        verify(owner).showPlayer(plugin, admin);
        verify(owner, never()).listPlayer(admin);
    }
}
