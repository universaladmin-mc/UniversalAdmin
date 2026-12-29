package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.modules.moderation.importing.ImportSummary;
import dev.universaladmin.settings.SettingsService;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** The mutes in memory: known from the login on, and right without asking the database again. */
class ModerationPlayerStatusTest {

    private final UUID id = UUID.randomUUID();
    private final PunishmentService punishments = mock(PunishmentService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final ModerationPlayerStatus status = new ModerationPlayerStatus(
            punishments, new VanishRuntimeState(), mock(StaffModeState.class), new FreezeRuntimeState(), mock(GodmodeState.class),
            mock(StaffToolItems.class), mock(StaffModeService.class), settings);
    private final Punishment mute =
            Punishment.issue(PunishmentType.MUTE, id, "Steve", null, null, "Admin", "Spam", null).withId(7);

    @BeforeEach
    void setUp() {
        when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(punishments.count(any())).thenReturn(CompletableFuture.completedFuture(0));
    }

    private Player player() {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        return player;
    }

    private void join() {
        PlayerJoinEvent event = mock(PlayerJoinEvent.class);
        Player player = player();
        when(event.getPlayer()).thenReturn(player);
        status.onJoin(event);
    }

    private void quit() {
        PlayerQuitEvent event = mock(PlayerQuitEvent.class);
        Player player = player();
        when(event.getPlayer()).thenReturn(player);
        status.onQuit(event);
    }

    private void executed(Object value) {
        status.onActionEvent(new ActionEvent.Executed<>(
                ActionId.core("moderation.any"), mock(ActionContext.class), null,
                new ActionResult.Success<>(value, Map.of(), null, List.of())));
    }

    /** The database is still being asked when the first message, sign or command comes. */
    @Test
    void aMuteLoadedAtLoginCountsFromTheMomentOfTheJoin() {
        when(punishments.activeMutes(id)).thenReturn(new CompletableFuture<>());

        status.login(id, List.of(mute));
        assertFalse(status.loaded(id));
        join();

        assertTrue(status.loaded(id));
        assertEquals(7, status.chatMutePunishment(id).orElseThrow().id());
    }

    /** What {@link MuteGuardListener} is going to stop, for whoever looks at a message before it. */
    @Test
    void tellsWhatAMuteStopsBesidesTheChat() {
        when(settings.get(ModerationSettings.MUTE_BLOCKED_COMMANDS)).thenReturn(List.of("msg"));
        when(settings.get(ModerationSettings.MUTE_BLOCK_WRITING)).thenReturn(true);
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class)) {
            bukkit.when(Bukkit::getCommandMap).thenReturn(mock(CommandMap.class));
            assertFalse(status.muteBlocksCommand(id, "/msg Steve hi"));
            assertFalse(status.muteBlocksWriting(id));

            status.login(id, List.of(mute));
            join();
            when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of(mute)));
            executed(mute);

            assertTrue(status.muteBlocksCommand(id, "/minecraft:msg Steve hi"));
            assertFalse(status.muteBlocksCommand(id, "/me waves"));
            assertTrue(status.muteBlocksWriting(id));
            when(settings.get(ModerationSettings.MUTE_BLOCK_WRITING)).thenReturn(false);
            assertFalse(status.muteBlocksWriting(id));
        }
    }

    /** Logging in a second time throws the first connection out - whose quit must not forget the new login. */
    @Test
    void theQuitOfAnEarlierConnectionDoesNotForgetTheNewLogin() {
        when(punishments.activeMutes(id)).thenReturn(new CompletableFuture<>());
        join();

        status.login(id, List.of(mute));
        quit();
        join();

        assertTrue(status.chatMutePunishment(id).isPresent());
    }

    @Test
    void aMuteIssuedBetweenLoginAndJoinCounts() {
        when(punishments.activeMutes(id)).thenReturn(new CompletableFuture<>());
        status.login(id, List.of());

        executed(mute);
        join();

        assertTrue(status.chatMutePunishment(id).isPresent());
    }

    /** No audit entry is involved, so audit.enabled: false changes nothing. */
    @Test
    void issuingAndLiftingCountAtOnceWithoutWaitingForTheDatabase() {
        join();
        when(punishments.activeMutes(id)).thenReturn(new CompletableFuture<>());

        executed(mute);
        assertTrue(status.chatMutePunishment(id).isPresent());

        executed(List.of(mute.revoke(Instant.now(), "Admin")));
        assertTrue(status.chatMutePunishment(id).isEmpty());
        assertTrue(status.loaded(id));
    }

    @Test
    void anOlderAnswerThatArrivesLateDoesNotUndoANewerOne() {
        CompletableFuture<List<Punishment>> slow = new CompletableFuture<>();
        when(punishments.activeMutes(id)).thenReturn(slow);
        join();
        when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of(mute)));
        status.refresh(id);

        slow.complete(List.of());

        assertTrue(status.chatMutePunishment(id).isPresent());
    }

    @Test
    void anImportReloadsEveryoneOnline() {
        join();
        when(punishments.activeMutes(id)).thenReturn(CompletableFuture.completedFuture(List.of(mute)));

        executed(mock(ImportSummary.class));

        assertTrue(status.chatMutePunishment(id).isPresent());
    }

    @Test
    void theNumbersFollowEveryPunishment() {
        join();
        when(punishments.count(any())).thenReturn(CompletableFuture.completedFuture(3));
        when(punishments.count(eq(new PunishmentQuery(id, Set.of(PunishmentType.WARN), true, 1))))
                .thenReturn(CompletableFuture.completedFuture(2));

        executed(Punishment.issue(PunishmentType.WARN, id, "Steve", null, null, "Admin", "Spam", null).withId(8));

        assertEquals(2, status.activeWarnings(id));
        assertEquals(3, status.punishments(id));
    }
}
