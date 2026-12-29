package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.StaffModeService.EntryOutcome;
import dev.universaladmin.modules.moderation.StaffModeService.ExitOutcome;
import dev.universaladmin.modules.moderation.StaffModeService.RecoveryOutcome;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.GameMode;
import org.bukkit.entity.Player;
import org.bukkit.persistence.PersistentDataContainer;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Staff mode with a database and a main thread that answer later: whatever
 * the player does in between - drop something, leave, press the button again -
 * they end up with exactly their own things, once.
 *
 * <p>An inventory here is a piece of text. Real items need a running server,
 * so {@link PaperStaffModeLoadout} is not covered.
 */
class StaffModeServiceTest {

    private static final String TOOLS = "tools";

    private final UUID id = UUID.randomUUID();
    private final Map<String, Boolean> permanentData = new HashMap<>();
    private final Deque<Runnable> mainThread = new ArrayDeque<>();
    private final Repository repository = new Repository();
    private final Inventories inventories = new Inventories();
    private final StaffModeState state = new StaffModeState();
    private final GodmodeState godmode = new GodmodeState();
    private final VanishRuntimeState vanished = new VanishRuntimeState();
    private final SettingsService settings = mock(SettingsService.class);
    private Player player;
    private VanishService vanish;
    private StaffModeService service;
    private MockedStatic<Bukkit> bukkit;
    private Consumer<Player> beforeEntry = entering -> { };
    private final List<String> seen = new ArrayList<>();

    @BeforeEach
    void setUp() {
        when(settings.get(any())).thenReturn(true);
        player = newPlayer();
        bukkit = Mockito.mockStatic(Bukkit.class);
        online(player);
        inventories.carried = "diamonds";
        CollisionState collision = new CollisionState();
        vanish = new VanishService(mock(VanishRepository.class), vanished, VanishVisibilityPolicy.bypassPermissionOnly(),
                collision, state, mock(MessageService.class), settings, mock(Plugin.class));
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setLevel(Level.OFF);
        service = new StaffModeService(repository, state, godmode, collision, vanish, inventories, settings, new Later(), quiet,
                entering -> beforeEntry.accept(entering));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private Player newPlayer() {
        Player joined = mock(Player.class);
        PersistentDataContainer data = mock(PersistentDataContainer.class);
        when(joined.getUniqueId()).thenReturn(id);
        when(joined.getPersistentDataContainer()).thenReturn(data);
        when(data.has(GodmodeMarker.KEY, PersistentDataType.BYTE)).thenAnswer(call -> permanentData.getOrDefault("godmode", false));
        return joined;
    }

    private void online(Player who) {
        bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(who);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(who == null ? List.of() : List.of(who));
    }

    /** The quit event, then the player is gone. */
    private void quit() {
        service.leave(player);
        online(null);
    }

    private void runMainThread() {
        while (!mainThread.isEmpty()) {
            mainThread.poll().run();
        }
    }

    private <T> T finish(CompletableFuture<T> future) {
        runMainThread();
        return future.join();
    }

    @Test
    void enteringAndLeavingStaffModeGivesTheInventoryBack() {
        assertEquals(EntryOutcome.ENTERED, finish(service.enter(player)));
        assertEquals(TOOLS, inventories.carried);
        assertTrue(state.isActive(id));
        assertTrue(godmode.isEnabled(id));
        assertTrue(vanished.isVanished(id));
        assertEquals(1, repository.rows.size());

        assertEquals(ExitOutcome.RESTORED, finish(service.exit(player)));
        assertEquals("diamonds", inventories.carried);
        assertFalse(state.isActive(id));
        assertFalse(godmode.isEnabled(id));
        assertFalse(vanished.isVanished(id));
        assertTrue(repository.rows.isEmpty());
    }

    /** For the inventory backups: the player's own things, not the tools. */
    @Test
    void theInventoryCanBeStoredRightBeforeItIsTaken() {
        beforeEntry = entering -> {
            assertFalse(state.isActive(id));
            assertFalse(service.isRecovering(id));
            seen.add(inventories.carried);
        };

        finish(service.enter(player));

        assertEquals(List.of("diamonds"), seen);
        assertEquals(TOOLS, inventories.carried);
    }

    @Test
    void untilACrashedSessionIsRecoveredTheInventoryIsNotComplete() {
        repository.rows.put(id, snapshot("from before the crash", 1));
        CompletableFuture<RecoveryOutcome> recovering = service.recover(id);
        while (!service.isRecovering(id)) {
            mainThread.remove().run();
        }

        // Right after joining on a slow database: nobody switched anything, so "still switching" would be puzzling.
        assertEquals(EntryOutcome.RECOVERING, service.enter(player).join());
        CompletableFuture<RecoveryOutcome> byHand = service.recover(id);
        // Before the automatic one goes on, as if its snapshot were still being loaded.
        mainThread.removeLast().run();
        assertEquals(RecoveryOutcome.RECOVERING, byHand.join());
        finish(recovering);

        assertFalse(service.isRecovering(id));
    }

    @Test
    void enterDoesNotTouchTheInventoryWhileASnapshotWaitsToBeRecovered() {
        repository.rows.put(id, snapshot("crashed", 1));

        assertEquals(EntryOutcome.ALREADY_ACTIVE, finish(service.enter(player)));
        assertEquals("diamonds", inventories.carried);
        assertEquals("crashed", content(repository.rows.get(id)));
    }

    @Test
    void exitWithoutASnapshotChangesNothing() {
        assertEquals(ExitOutcome.NO_SNAPSHOT, finish(service.exit(player)));
        assertEquals("diamonds", inventories.carried);
    }

    /** Two quick clicks: the second must not store the tools as the inventory to give back. */
    @Test
    void aSecondSwitchWaitsForTheFirst() {
        CompletableFuture<EntryOutcome> first = service.enter(player);
        assertEquals(EntryOutcome.BUSY, service.enter(player).join());
        assertEquals(ExitOutcome.BUSY, service.exit(player).join());

        assertEquals(EntryOutcome.ENTERED, finish(first));
        assertEquals(EntryOutcome.ALREADY_ACTIVE, service.enter(player).join());
        assertEquals("diamonds", content(repository.rows.get(id)));
    }

    /** Dropped on the ground while the snapshot was stored: giving the first snapshot back would double it. */
    @Test
    void whatIsStoredIsWhatIsTaken() {
        CompletableFuture<EntryOutcome> entering = service.enter(player);
        repository.afterSave = () -> inventories.carried = "nothing, dropped";

        assertEquals(EntryOutcome.ENTERED, finish(entering));
        assertEquals("nothing, dropped", content(repository.rows.get(id)));
        finish(service.exit(player));
        assertEquals("nothing, dropped", inventories.carried);
    }

    @Test
    void whoLeavesWhileEnteringKeepsTheInventory() {
        CompletableFuture<EntryOutcome> entering = service.enter(player);
        repository.afterSave = this::quit;

        assertEquals(EntryOutcome.LEFT, finish(entering));
        assertEquals("diamonds", inventories.carried);
        assertFalse(state.isActive(id));
        assertTrue(repository.rows.isEmpty());
    }

    /** Minecraft saves the player right after the quit event: with their own things, or those are gone. */
    @Test
    void whoLeavesInStaffModeHasTheirInventoryBackBeforeItIsSaved() {
        finish(service.enter(player));

        service.leave(player);
        assertEquals("diamonds", inventories.carried);
        assertFalse(state.isActive(id));
        assertTrue(vanished.isVanished(id), "still vanished, or everyone reads that they left");

        online(null);
        runMainThread();
        assertTrue(repository.rows.isEmpty());
    }

    /** /admin staff and gone: the exit must not write to a player who was saved already. */
    @Test
    void whoLeavesWhileExitingGetsEverythingOnce() {
        finish(service.enter(player));
        CompletableFuture<ExitOutcome> exiting = service.exit(player);
        quit();
        inventories.writes = 0;

        assertEquals(ExitOutcome.LEFT, finish(exiting));
        assertEquals(0, inventories.writes);
        assertEquals("diamonds", inventories.carried);
    }

    /** The database was away when the row should go: the next join must not bring yesterday's inventory back. */
    @Test
    void aSnapshotGivenBackOnceIsNeverGivenBackAgain() {
        finish(service.enter(player));
        repository.failDeletes = true;
        assertEquals(ExitOutcome.RESTORED, finish(service.exit(player)));
        inventories.carried = "diamonds, spent";
        assertEquals(1, repository.rows.size());

        repository.failDeletes = false;
        assertEquals(RecoveryOutcome.NO_SNAPSHOT, finish(service.recover(id)));
        assertEquals("diamonds, spent", inventories.carried);
        assertTrue(repository.rows.isEmpty());
    }

    @Test
    void aLeftoverRowDoesNotLockStaffMode() {
        finish(service.enter(player));
        repository.failDeletes = true;
        finish(service.exit(player));
        repository.failDeletes = false;

        assertEquals(EntryOutcome.ENTERED, finish(service.enter(player)));
        assertEquals("diamonds", content(repository.rows.get(id)));
    }

    @Test
    void aCrashedSessionIsRecoveredOnTheNextJoin() {
        repository.rows.put(id, snapshot("from before the crash", 1));
        inventories.carried = TOOLS;

        assertEquals(RecoveryOutcome.RECOVERED, finish(service.recover(id)));
        assertEquals("from before the crash", inventories.carried);
        assertTrue(repository.rows.isEmpty());
        assertEquals(RecoveryOutcome.NO_SNAPSHOT, finish(service.recover(id)));

        online(null);
        assertEquals(RecoveryOutcome.NOT_ONLINE, finish(service.recover(id)));
    }

    /** The server stops: Minecraft saves the players after the plugins, no quit event comes any more. */
    @Test
    void stoppingEndsEverySession() {
        finish(service.enter(player));

        service.leaveAll();

        assertEquals("diamonds", inventories.carried);
        assertFalse(state.isActive(id));
        assertFalse(vanished.isVanished(id));
        // The row is only known to be obsolete once the player was saved.
        assertEquals(1, repository.rows.size());
        assertEquals(RecoveryOutcome.NO_SNAPSHOT, finish(service.recover(id)));
        assertTrue(repository.rows.isEmpty());
    }

    @Test
    void ownGodmodeAndVanishOutliveStaffMode() {
        permanentData.put("godmode", true);
        godmode.setEnabled(id, true);
        vanish.apply(player, true);

        finish(service.enter(player));
        finish(service.exit(player));

        assertTrue(godmode.isEnabled(id));
        assertTrue(vanished.isVanished(id));
    }

    private static StaffModeSnapshot snapshot(String content, long createdAt) {
        return new StaffModeSnapshot(UUID.randomUUID(), content.getBytes(StandardCharsets.UTF_8), GameMode.SURVIVAL, 0f, 0,
                false, false, Instant.ofEpochMilli(createdAt));
    }

    private static String content(StaffModeSnapshot snapshot) {
        return new String(snapshot.inventoryData(), StandardCharsets.UTF_8);
    }

    /** What the player carries, as text; {@code returned} is the mark in their data. */
    private final class Inventories implements StaffModeLoadout {

        private String carried;
        private long returned;
        private long clock = 1_000;
        private int writes;

        @Override
        public StaffModeSnapshot capture(Player who) {
            return new StaffModeSnapshot(id, carried.getBytes(StandardCharsets.UTF_8), GameMode.SURVIVAL, 0f, 0, false, false,
                    Instant.ofEpochMilli(clock++));
        }

        @Override
        public boolean unchanged(Player who, StaffModeSnapshot snapshot) {
            return carried.equals(content(snapshot));
        }

        @Override
        public void equip(Player who) {
            writes++;
            carried = TOOLS;
        }

        @Override
        public void allowFlight(Player who) {
        }

        @Override
        public void giveBack(Player who, StaffModeSnapshot snapshot) {
            writes++;
            carried = content(snapshot);
            markGivenBack(who, snapshot);
        }

        @Override
        public void markGivenBack(Player who, StaffModeSnapshot snapshot) {
            returned = snapshot.createdAt().toEpochMilli();
        }

        @Override
        public boolean givenBack(Player who, StaffModeSnapshot snapshot) {
            return returned == snapshot.createdAt().toEpochMilli();
        }
    }

    /** Runs database work at once, but keeps the main thread's work until {@link #runMainThread}. */
    private final class Later implements TaskScheduler {

        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            mainThread.add(task);
        }

        @Override
        public void close() {
        }
    }

    private static final class Repository implements StaffModeSnapshotRepository {

        private final Map<UUID, StaffModeSnapshot> rows = new HashMap<>();
        private boolean failDeletes;
        private Runnable afterSave;

        @Override
        public CompletableFuture<Optional<StaffModeSnapshot>> findById(UUID id) {
            return CompletableFuture.completedFuture(Optional.ofNullable(rows.get(id)));
        }

        @Override
        public CompletableFuture<List<StaffModeSnapshot>> findAll() {
            return CompletableFuture.completedFuture(new ArrayList<>(rows.values()));
        }

        @Override
        public CompletableFuture<StaffModeSnapshot> save(StaffModeSnapshot entity) {
            rows.put(entity.playerId(), entity);
            if (afterSave != null) {
                Runnable once = afterSave;
                afterSave = null;
                once.run();
            }
            return CompletableFuture.completedFuture(entity);
        }

        @Override
        public CompletableFuture<Void> delete(StaffModeSnapshot snapshot) {
            if (failDeletes) {
                return CompletableFuture.failedFuture(new IllegalStateException("database is away"));
            }
            rows.values().removeIf(row -> row.createdAt().equals(snapshot.createdAt()));
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<Void> deleteById(UUID id) {
            rows.remove(id);
            return CompletableFuture.completedFuture(null);
        }
    }
}
