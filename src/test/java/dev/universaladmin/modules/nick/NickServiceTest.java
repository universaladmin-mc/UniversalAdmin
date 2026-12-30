package dev.universaladmin.modules.nick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/**
 * Under which name Paper has a nicked player at the moments it writes a name
 * down - in its index of who is online, in the player's saved data - and what
 * the others see meanwhile.
 */
@SuppressWarnings("deprecation")
class NickServiceTest {

    private static final String REAL = "Juniper_V";
    private static final String NICK = "Thistle";

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final Player viewer = mock(Player.class);
    private final Player blind = mock(Player.class);
    private final TaskScheduler scheduler = mock(TaskScheduler.class);
    private final List<Runnable> nextTick = new ArrayList<>();
    private final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
    private final NickService nicks = new NickService(mock(NickRepository.class), new NickRuntimeState(), mock(NetworkService.class),
            mock(SettingsService.class), mock(MessageService.class), scheduler, mock(Plugin.class), Logger.getAnonymousLogger());

    private String name = REAL;
    private boolean shown = true;
    /** The names the viewer has read, in order. */
    private final List<String> read = new ArrayList<>();

    @BeforeEach
    void online() {
        PlayerProfile real = profile(REAL);
        when(real.getProperties()).thenReturn(Set.of());
        when(player.getUniqueId()).thenReturn(id);
        when(player.getPlayerProfile()).thenReturn(real);
        doAnswer(call -> {
            name = call.<PlayerProfile>getArgument(0).getName();
            read();
            return null;
        }).when(player).setPlayerProfile(any());
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.canSee(player)).thenAnswer(call -> shown);
        doAnswer(call -> shown = false).when(viewer).hidePlayer(any(Plugin.class), any(Player.class));
        doAnswer(call -> shown = false).when(viewer).hidePlayer(player);
        doAnswer(call -> {
            shown = true;
            read();
            return null;
        }).when(viewer).showPlayer(any(Plugin.class), any(Player.class));
        when(blind.getUniqueId()).thenReturn(UUID.randomUUID());
        doAnswer(call -> nextTick.add(call.getArgument(0))).when(scheduler).runOnMainThread(any());
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(player, viewer, blind));
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        bukkit.when(() -> Bukkit.getPlayer(viewer.getUniqueId())).thenReturn(viewer);
        bukkit.when(() -> Bukkit.getPlayer(blind.getUniqueId())).thenReturn(blind);
        bukkit.when(() -> Bukkit.createProfileExact(any(), anyString())).thenAnswer(call -> profile(call.getArgument(1)));
    }

    @AfterEach
    void close() {
        bukkit.close();
    }

    private static PlayerProfile profile(String name) {
        PlayerProfile profile = mock(PlayerProfile.class);
        when(profile.getName()).thenReturn(name);
        return profile;
    }

    private void read() {
        if (shown) {
            read.add(name);
        }
    }

    private void nick() {
        nicks.wear(player, new NickRecord(id, REAL, NICK, null, Instant.now()));
        assertEquals(NICK, name);
    }

    /** With the nick on, Paper would find them by it for good, whoever has it by then. */
    @Test
    void aRespawnHappensUnderTheOwnNameAndNobodyReadsIt() {
        nick();

        nicks.respawning(player);
        assertEquals(REAL, name, "what Paper puts into its index");
        assertFalse(shown);

        nicks.respawned(player);
        assertEquals(NICK, name);
        assertTrue(shown);
        assertEquals(List.of(NICK, NICK), read);
        verify(blind, never()).showPlayer(any(Plugin.class), any(Player.class));

        int before = read.size();
        nextTick.forEach(Runnable::run);
        assertEquals(before, read.size(), "that was all");
    }

    /** Another plugin may move them elsewhere, or the game may give up on it. */
    @Test
    void aRespawnThatNeverEndsGivesTheNickBackToo() {
        nick();

        nicks.respawning(player);
        nextTick.forEach(Runnable::run);

        assertEquals(NICK, name);
        assertTrue(shown);
    }

    @Test
    void aNickThatEndsMeanwhileStaysOff() {
        nick();
        nicks.respawning(player);
        assertTrue(nicks.takeOff(player).isPresent());

        nicks.respawned(player);

        assertEquals(REAL, name);
        assertTrue(shown);
    }

    /** {@code /unnick} or {@code /deop} while they look at the death screen. */
    @Test
    void aNickThatEndedOnTheDeathScreenStaysOff() {
        nick();
        assertTrue(nicks.takeOff(player).isPresent());

        nicks.respawning(player);
        nicks.respawned(player);

        assertEquals(REAL, name);
        assertTrue(shown);
        assertEquals(List.of(), nextTick);
    }

    /** What is saved then is the name every plugin gets that asks about somebody offline. */
    @Test
    void whoLeavesIsSavedUnderTheOwnNameAndNobodyReadsIt() {
        nick();

        nicks.leave(player);

        assertEquals(REAL, name);
        assertEquals(List.of(NICK), read);
        assertTrue(nicks.active(id).isEmpty());

        nick();
        nicks.arrive(player);
        assertTrue(shown, "whoever saw them does so again");
        assertEquals(List.of(NICK, NICK), read);
        verify(blind, never()).showPlayer(any(Plugin.class), any(Player.class));
    }

    @Test
    void whoLeavesWhileTheyRespawnIsSeenAgainWhenTheyComeBack() {
        nick();
        nicks.respawning(player);
        nicks.leave(player);
        nextTick.forEach(Runnable::run);
        assertEquals(REAL, name);
        assertFalse(shown);

        nicks.arrive(player);

        assertTrue(shown);
    }

    /** They would all read the real names of the staff in the last moment. */
    @Test
    void whenTheServerStopsNobodyReadsTheOwnName() {
        nick();
        bukkit.when(Bukkit::isStopping).thenReturn(true);

        nicks.takeAllOff();

        assertEquals(REAL, name, "what is saved about them");
        assertEquals(List.of(NICK), read);
        verify(viewer, never()).hidePlayer(any(Plugin.class), any(Player.class));
    }

    @Test
    void whenOnlyTheModuleStopsTheyAreThereAsThemselves() {
        nick();

        nicks.takeAllOff();

        assertEquals(List.of(NICK, REAL), read);
        assertTrue(shown);
    }

    @Test
    void withoutANickNothingHappens() {
        nicks.respawning(player);
        nicks.respawned(player);
        nicks.leave(player);
        nicks.arrive(player);

        verify(player, never()).setPlayerProfile(any());
        verify(viewer, never()).hidePlayer(any(Plugin.class), any(Player.class));
        assertEquals(List.of(), nextTick);
    }
}
