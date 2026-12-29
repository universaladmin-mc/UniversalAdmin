package dev.universaladmin.modules.moderation;

import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Orchestrates Enter/Exit/Recover. The crash-safety requirement ("persist
 * the staff snapshot before the player's inventory is changed") is an
 * ordering property of {@link #enter}, not a flag anywhere: the inventory
 * is never cleared until the snapshot's {@code save} future has already
 * resolved successfully, so a crash between those two steps simply never
 * mutates anything - the player keeps their real inventory and next login
 * has no snapshot to recover (nothing was lost, nothing needs recovering).
 * "If a snapshot already exists, don't blindly overwrite it" is the
 * {@code repository.findById} check at the top of {@link #enter}.
 *
 * <p>The database answers later than the player acts. So one switch at a
 * time runs per player ({@link #switching}), the player is looked up again
 * after every wait, and what is stored must still be what they carry
 * ({@link StaffModeLoadout#unchanged}) before it is taken from them.
 *
 * <p>Whoever leaves the server leaves staff mode ({@link #leave}): their own
 * inventory is what Minecraft saves, not the tools. A snapshot is only left
 * in the database by a crash.
 */
public final class StaffModeService {

    /** How often the snapshot is taken again because the player's inventory changed while it was stored. */
    private static final int ENTRY_ATTEMPTS = 5;

    public enum EntryOutcome {
        ENTERED,
        /** In staff mode already, or a snapshot is waiting to be recovered - see class javadoc. */
        ALREADY_ACTIVE,
        /** Another switch of this player is still running. */
        BUSY,
        /** They have just joined, and whether a crash left something of theirs behind is still being looked up. */
        RECOVERING,
        /** The player left in the meantime - nothing was changed. */
        LEFT
    }

    public enum ExitOutcome {
        RESTORED,
        NO_SNAPSHOT,
        BUSY,
        LEFT
    }

    public enum RecoveryOutcome {
        RECOVERED,
        NOT_ONLINE,
        NO_SNAPSHOT,
        BUSY,
        /** They have just joined: the same is running for them already. */
        RECOVERING
    }

    /** One running enter/exit. */
    private static final class Switch {
        /** The player disconnected since. */
        private volatile boolean left;
        /** A snapshot a crash left behind is being looked for or given back. */
        private volatile boolean recovering;
        /** On its way to the database, while the player still has everything in it. */
        private volatile StaffModeSnapshot stored;
    }

    private final StaffModeSnapshotRepository repository;
    private final StaffModeState state;
    private final GodmodeState godmodeState;
    private final CollisionState collisionState;
    private final VanishService vanishService;
    private final StaffModeLoadout loadout;
    private final SettingsService settings;
    private final TaskScheduler scheduler;
    private final Logger logger;
    private final Consumer<Player> beforeEntry;
    private final Map<UUID, Switch> switching = new ConcurrentHashMap<>();
    /** What the players in staff mode on this server get back. */
    private final Map<UUID, StaffModeSnapshot> sessions = new ConcurrentHashMap<>();

    StaffModeService(
            StaffModeSnapshotRepository repository, StaffModeState state, GodmodeState godmodeState,
            CollisionState collisionState, VanishService vanishService, StaffModeLoadout loadout,
            SettingsService settings, TaskScheduler scheduler, Logger logger) {
        this(repository, state, godmodeState, collisionState, vanishService, loadout, settings, scheduler, logger, player -> { });
    }

    /** @param beforeEntry sees the player right before their inventory makes room for the tools, not in staff mode yet */
    StaffModeService(
            StaffModeSnapshotRepository repository, StaffModeState state, GodmodeState godmodeState,
            CollisionState collisionState, VanishService vanishService, StaffModeLoadout loadout,
            SettingsService settings, TaskScheduler scheduler, Logger logger, Consumer<Player> beforeEntry) {
        this.repository = repository;
        this.state = state;
        this.godmodeState = godmodeState;
        this.collisionState = collisionState;
        this.vanishService = vanishService;
        this.loadout = loadout;
        this.settings = settings;
        this.scheduler = scheduler;
        this.logger = logger;
        this.beforeEntry = beforeEntry;
    }

    public boolean isActive(UUID playerId) {
        return state.isActive(playerId);
    }

    /** Whether {@code playerId} may still get their inventory back after a crash - until then what they carry is not all of it. */
    boolean isRecovering(UUID playerId) {
        Switch running = switching.get(playerId);
        return running != null && running.recovering && !running.left;
    }

    public CompletableFuture<EntryOutcome> enter(Player player) {
        UUID id = player.getUniqueId();
        if (state.isActive(id)) {
            return CompletableFuture.completedFuture(EntryOutcome.ALREADY_ACTIVE);
        }
        Switch entry = new Switch();
        if (!claim(id, entry)) {
            return CompletableFuture.completedFuture(isRecovering(id) ? EntryOutcome.RECOVERING : EntryOutcome.BUSY);
        }
        return repository.findById(id)
                .thenCompose(existing -> existing.isEmpty()
                        ? CompletableFuture.completedFuture(true)
                        : clearLeftover(id, entry, existing.get()))
                .thenCompose(free -> free
                        ? scheduler.supplyOnMainThread(() -> online(id, entry).map(loadout::capture))
                                .thenCompose(snapshot -> snapshot.isEmpty()
                                        ? CompletableFuture.completedFuture(EntryOutcome.LEFT)
                                        : saveThenEquip(id, entry, snapshot.get(), ENTRY_ATTEMPTS))
                        : CompletableFuture.completedFuture(EntryOutcome.ALREADY_ACTIVE))
                .whenComplete((outcome, error) -> switching.remove(id, entry));
    }

    /**
     * {@code false} if {@code existing} still waits to be recovered. One that
     * was given back and only could not be deleted goes now - entering
     * without it gone would leave two.
     */
    private CompletableFuture<Boolean> clearLeftover(UUID id, Switch entry, StaffModeSnapshot existing) {
        return scheduler.supplyOnMainThread(() -> online(id, entry).filter(player -> loadout.givenBack(player, existing)).isPresent())
                .thenCompose(givenBack -> givenBack
                        ? repository.delete(existing).thenApply(ignored -> true)
                        : CompletableFuture.completedFuture(false));
    }

    /** The inventory is not touched until the save has resolved - see class javadoc. */
    private CompletableFuture<EntryOutcome> saveThenEquip(UUID id, Switch entry, StaffModeSnapshot snapshot, int attempts) {
        entry.stored = snapshot;
        return repository.save(snapshot)
                .thenCompose(saved -> scheduler.supplyOnMainThread(() -> {
                    Player player = online(id, entry).orElse(null);
                    if (player == null) {
                        return Optional.<StaffModeSnapshot>empty();
                    }
                    if (loadout.unchanged(player, snapshot)) {
                        entry.stored = null;
                        begin(player, snapshot);
                        return Optional.of(snapshot);
                    }
                    // Picked up, dropped or used something while it was stored - what is stored must never come back.
                    loadout.markGivenBack(player, snapshot);
                    return Optional.of(loadout.capture(player));
                }))
                .thenCompose(current -> {
                    if (current.isPresent() && current.get() == snapshot) {
                        return CompletableFuture.completedFuture(EntryOutcome.ENTERED);
                    }
                    if (current.isPresent() && attempts > 1) {
                        return saveThenEquip(id, entry, current.get(), attempts - 1);
                    }
                    return repository.delete(snapshot)
                            .thenApply(ignored -> current.isPresent() ? EntryOutcome.BUSY : EntryOutcome.LEFT);
                });
    }

    public CompletableFuture<ExitOutcome> exit(Player player) {
        UUID id = player.getUniqueId();
        StaffModeSnapshot session = sessions.get(id);
        Switch exit = new Switch();
        exit.recovering = session == null;
        if (!claim(id, exit)) {
            return CompletableFuture.completedFuture(ExitOutcome.BUSY);
        }
        CompletableFuture<Optional<StaffModeSnapshot>> stored = session != null
                ? CompletableFuture.completedFuture(Optional.of(session))
                : repository.findById(id);
        return stored
                .thenCompose(snapshot -> snapshot.isEmpty()
                        ? CompletableFuture.completedFuture(ExitOutcome.NO_SNAPSHOT)
                        : scheduler.supplyOnMainThread(() -> restore(id, exit, snapshot.get()))
                                .thenCompose(outcome -> outcome == ExitOutcome.LEFT
                                        ? CompletableFuture.completedFuture(outcome)
                                        : forget(snapshot.get()).thenApply(ignored -> outcome)))
                .whenComplete((outcome, error) -> switching.remove(id, exit));
    }

    /**
     * Same operation as {@link #exit}, by target id - the recovery
     * command/listener need to distinguish "not online" from "nothing to
     * recover". Resolves the target on the main thread, like every other
     * {@code Bukkit.getPlayer} lookup in this codebase.
     */
    public CompletableFuture<RecoveryOutcome> recover(UUID targetId) {
        return scheduler.supplyOnMainThread(() -> Optional.ofNullable(Bukkit.getPlayer(targetId)))
                .thenCompose(player -> player.isEmpty()
                        ? CompletableFuture.completedFuture(RecoveryOutcome.NOT_ONLINE)
                        : exit(player.get()).thenApply(outcome -> switch (outcome) {
                            case RESTORED -> RecoveryOutcome.RECOVERED;
                            case NO_SNAPSHOT -> RecoveryOutcome.NO_SNAPSHOT;
                            case BUSY -> isRecovering(targetId) ? RecoveryOutcome.RECOVERING : RecoveryOutcome.BUSY;
                            case LEFT -> RecoveryOutcome.NOT_ONLINE;
                        }));
    }

    /**
     * The player disconnects: gives their own things back while Minecraft has
     * not saved them yet, so what is saved is their inventory and never the
     * tools. Main thread, from the quit event.
     */
    public void leave(Player player) {
        UUID id = player.getUniqueId();
        Switch running = switching.get(id);
        if (running != null) {
            running.left = true;
            if (running.stored != null) {
                loadout.markGivenBack(player, running.stored);
            }
        }
        StaffModeSnapshot snapshot = sessions.get(id);
        if (snapshot == null) {
            return;
        }
        // Still vanished for the rest of the quit - nobody sees them appear.
        end(player, snapshot);
        // A tick later: saved with the player by then.
        scheduler.runOnMainThread(() -> forget(snapshot));
    }

    /** Flight and protection again, after a respawn or a gamemode change took them. Main thread only. */
    public void reapply(Player player) {
        UUID id = player.getUniqueId();
        if (state.isActive(id)) {
            loadout.allowFlight(player);
            player.setInvulnerable(godmodeState.isEnabled(id));
            collisionState.refresh(player, vanishService.isVanished(id), settings.get(ModerationSettings.STAFFMODE_AUTO_NOCOLLISION));
        }
    }

    /**
     * Ends every session before the module stops. The rows stay: they are
     * known as given back (see {@link StaffModeLoadout#givenBack}) and go
     * the next time the player joins - only then their inventory is saved
     * for sure. Main thread only.
     */
    void leaveAll() {
        sessions.forEach((id, snapshot) -> {
            Player player = Bukkit.getPlayer(id);
            if (player == null) {
                return;
            }
            try {
                endAndShow(player, snapshot);
            } catch (RuntimeException e) {
                // The others get their inventories back all the same.
                logger.log(Level.WARNING, "Could not end staff mode for " + id, e);
            }
        });
    }

    /** One switch at a time - one whose player left does not hold up the player who is back. */
    private boolean claim(UUID id, Switch next) {
        return switching.merge(id, next, (running, claimed) -> running.left ? claimed : running) == next;
    }

    /** The player {@code id}, unless they left since {@code running} started. */
    private static Optional<Player> online(UUID id, Switch running) {
        return running.left ? Optional.empty() : Optional.ofNullable(Bukkit.getPlayer(id));
    }

    private void begin(Player player, StaffModeSnapshot snapshot) {
        UUID id = player.getUniqueId();
        beforeEntry.accept(player);
        sessions.put(id, snapshot);
        state.setActive(id, true);
        loadout.equip(player);

        // Unconditional per the spec: staff mode always blocks damage while
        // active (StaffModeGuardListener handles pickup/block-break the same way).
        godmodeState.setEnabled(id, true);
        player.setInvulnerable(true);

        if (settings.get(ModerationSettings.STAFFMODE_AUTO_VANISH) && !vanishService.isVanished(id)) {
            state.setAutoVanished(id, true);
            vanishService.apply(player, true);
        }
        collisionState.refresh(player, vanishService.isVanished(id), settings.get(ModerationSettings.STAFFMODE_AUTO_NOCOLLISION));
    }

    private ExitOutcome restore(UUID id, Switch exit, StaffModeSnapshot snapshot) {
        Player player = online(id, exit).orElse(null);
        if (player == null) {
            // Not theirs to give back any more: what was open was closed by leave(), a stored snapshot waits for the next join.
            return ExitOutcome.LEFT;
        }
        if (loadout.givenBack(player, snapshot)) {
            sessions.remove(id);
            state.setActive(id, false);
            return ExitOutcome.NO_SNAPSHOT;
        }
        endAndShow(player, snapshot);
        return ExitOutcome.RESTORED;
    }

    /** {@link #end}, and the vanish that staff mode started ends too - one the player switched on themselves stays. */
    private void endAndShow(Player player, StaffModeSnapshot snapshot) {
        UUID id = player.getUniqueId();
        boolean autoVanished = state.isAutoVanished(id);
        end(player, snapshot);
        if (autoVanished && vanishService.isVanished(id)) {
            vanishService.apply(player, false);
        }
    }

    /** Gives {@code snapshot} back and takes the protections off - except godmode the player had switched on themselves. */
    private void end(Player player, StaffModeSnapshot snapshot) {
        UUID id = player.getUniqueId();
        loadout.giveBack(player, snapshot);
        sessions.remove(id);
        state.setActive(id, false);
        boolean godmode = GodmodeMarker.marked(player);
        godmodeState.setEnabled(id, godmode);
        player.setInvulnerable(godmode);
        collisionState.refresh(player, vanishService.isVanished(id), false);
    }

    /** Deletes the row of a snapshot that was given back; one that stays is recognised as such next time. */
    private CompletableFuture<Void> forget(StaffModeSnapshot snapshot) {
        return repository.delete(snapshot).exceptionally(error -> {
            logger.log(Level.WARNING, "Could not delete the staff-mode snapshot of " + snapshot.playerId()
                    + " - their inventory was given back, it is deleted the next time they join", error);
            return null;
        });
    }
}
