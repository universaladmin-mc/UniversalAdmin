package dev.universaladmin.modules.backups;

import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Gives backups back - at once, or as soon as the player can get it (ADR
 * 0030). Made so that nothing ever exists twice or is lost on the way:
 *
 * <ol>
 *   <li>One restore per player at a time, and at most one waiting. The
 *       right to carry one out is won in the database - by counting the
 *       restore on the backup, or by removing the waiting order - so two
 *       staff members, or two servers, never both do.</li>
 *   <li>What the player carries is stored as a backup first.</li>
 *   <li>Everything is replaced in one tick, and only if the player still
 *       carries exactly what was stored. If they moved something meanwhile,
 *       step 2 is repeated.</li>
 *   <li>If they left, died or entered staff mode meanwhile, the restore
 *       waits instead.</li>
 * </ol>
 */
public final class RestoreService {

    /** The network message "there is a restore waiting for this player". */
    public static final String NETWORK_TOPIC = "backups.restore-waiting";

    /**
     * How long a restore waits after its player joined. Staff mode gives the
     * inventory back after a crash, and plugins that synchronize inventories
     * between servers load them, in the first moments after the join - and
     * would overwrite what was restored.
     */
    static final Duration AFTER_JOIN = Duration.ofSeconds(2);

    private static final int ATTEMPTS = 5;

    /** @param expectedRestores the {@link BackupSummary#restores()} the staff member saw */
    public record Request(UUID playerId, String playerName, long backupId, RestoreScope scope, boolean onThisServer,
            int expectedRestores, String by, UUID byId) {
    }

    private final BackupService backups;
    private final RestoreOrderRepository orders;
    private final PlayerInventories players;
    private final NetworkService network;
    private final TaskScheduler scheduler;
    private final Logger logger;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();
    /** The waiting restores of players on this server. */
    private final Map<UUID, Due> waiting = new ConcurrentHashMap<>();

    /** @param from when the player can get it at the earliest */
    private record Due(RestoreOrder order, Instant from) {
    }

    public RestoreService(BackupService backups, RestoreOrderRepository orders, PlayerInventories players,
            NetworkService network, TaskScheduler scheduler, Logger logger) {
        this.backups = backups;
        this.orders = orders;
        this.players = players;
        this.network = network;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** Whether something that happened on {@code server} happened here - always outside a network. */
    public boolean here(String server) {
        return server == null || !network.enabled() || server.equalsIgnoreCase(network.serverName());
    }

    public CompletableFuture<Optional<RestoreOrder>> waitingFor(UUID playerId) {
        return orders.find(playerId);
    }

    /** {@code false} if it is not waiting any more. */
    public CompletableFuture<Boolean> cancel(RestoreOrder order) {
        return orders.remove(order);
    }

    // --- A staff member restores ------------------------------------------------

    public CompletableFuture<RestoreOutcome> restore(Request request) {
        return exclusively(request.playerId(), () -> orders.find(request.playerId()).thenCompose(open -> open.isPresent()
                ? done(new RestoreOutcome.AlreadyWaiting(open.get()))
                : backups.load(request.backupId()).thenCompose(loaded -> loaded
                        .filter(backup -> backup.summary().playerId().equals(request.playerId()))
                        .map(backup -> restore(request, backup))
                        .orElseGet(() -> done(new RestoreOutcome.NotFound())))));
    }

    private CompletableFuture<RestoreOutcome> restore(Request request, BackupService.Loaded backup) {
        BackupSummary summary = backup.summary();
        if (summary.restores() != request.expectedRestores()) {
            return done(new RestoreOutcome.RestoredMeanwhile(summary));
        }
        String server = !network.enabled() ? null : request.onThisServer() ? network.serverName() : summary.place().server();
        RestoreOrder order = new RestoreOrder(request.playerId(), request.playerName(), summary.id(), request.scope(), server,
                request.by(), request.byId(), Instant.now().truncatedTo(ChronoUnit.MILLIS));
        if (!here(server)) {
            // The server it was taken on can read it for sure; whether this one can does not matter.
            return queue(order, RestoreOutcome.Until.OTHER_SERVER);
        }
        if (!backup.contents().readable(request.scope())) {
            return done(new RestoreOutcome.Unreadable());
        }
        return scheduler.supplyOnMainThread(() -> players.state(request.playerId())).thenCompose(state -> {
            if (state != PlayerInventories.State.READY) {
                return queue(order, until(state));
            }
            return backups.markRestored(summary, order.requestedBy()).thenCompose(mine -> mine
                    ? apply(order, backup, 1)
                    : backups.find(summary.id()).thenApply(now -> new RestoreOutcome.RestoredMeanwhile(now.orElse(summary))));
        });
    }

    // --- A waiting restore ------------------------------------------------------

    /** Looks for a waiting restore of a player who just joined this server. */
    public CompletableFuture<Void> onJoin(UUID playerId) {
        return lookFor(playerId, AFTER_JOIN);
    }

    /** Another server stored a restore for a player who may be on this one. */
    public CompletableFuture<Void> onAnnounced(UUID playerId) {
        return lookFor(playerId, Duration.ZERO);
    }

    public void onQuit(UUID playerId) {
        waiting.remove(playerId);
    }

    private CompletableFuture<Void> lookFor(UUID playerId, Duration delay) {
        Instant from = Instant.now().plus(delay);
        return orders.find(playerId).thenAccept(order -> {
            if (order.isPresent() && here(order.get().server())) {
                waiting.put(playerId, new Due(order.get(), from));
            }
        }).exceptionally(error -> {
            logger.log(Level.WARNING, "Could not look for a waiting inventory restore of " + playerId, error);
            return null;
        });
    }

    /** The waiting restores that can happen right now. Main thread. */
    public List<RestoreOrder> due() {
        Instant now = Instant.now();
        return waiting.values().stream()
                .filter(due -> !now.isBefore(due.from()) && !running.contains(due.order().playerId()))
                .filter(due -> players.state(due.order().playerId()) == PlayerInventories.State.READY)
                .map(Due::order)
                .toList();
    }

    /** Carries out the restore waiting for {@code playerId}. Empty if there is none (any more), or not yet. */
    public CompletableFuture<Optional<RestoreOutcome.Applied>> applyWaiting(UUID playerId) {
        return exclusively(playerId, () -> orders.find(playerId).thenCompose(found -> {
            if (found.isEmpty() || !here(found.get().server())) {
                waiting.remove(playerId);
                return done(new RestoreOutcome.NotFound());
            }
            RestoreOrder order = found.get();
            return backups.load(order.backupId()).thenCompose(loaded -> applyWaiting(order, loaded.orElse(null)));
        })).thenApply(outcome -> outcome instanceof RestoreOutcome.Applied applied ? Optional.of(applied) : Optional.empty());
    }

    private CompletableFuture<RestoreOutcome> applyWaiting(RestoreOrder order, BackupService.Loaded backup) {
        if (backup == null || !backup.contents().readable(order.scope())) {
            // Stays stored, so staff see it and can call it off; tried again at the next join.
            waiting.remove(order.playerId());
            logger.warning("The inventory restore waiting for " + order.playerName() + " cannot be carried out: backup #"
                    + order.backupId() + (backup == null ? " does not exist any more." : " cannot be read on this server."));
            return done(new RestoreOutcome.Unreadable());
        }
        return orders.remove(order).thenCompose(mine -> {
            waiting.remove(order.playerId());
            if (!mine) {
                return done(new RestoreOutcome.NotFound());
            }
            return backups.markRestored(backup.summary(), order.requestedBy()).thenCompose(counted -> {
                if (!counted) {
                    logger.warning("The inventory restore waiting for " + order.playerName() + " was dropped: backup #"
                            + order.backupId() + " was restored on another server in the same moment.");
                    return done(new RestoreOutcome.NotFound());
                }
                return apply(order, backup, 1).handle((outcome, error) -> keepWaiting(order, outcome, error)).thenCompose(next -> next);
            });
        });
    }

    /** A waiting restore that did not work out this time is stored again instead of being forgotten. */
    private CompletableFuture<RestoreOutcome> keepWaiting(RestoreOrder order, RestoreOutcome outcome, Throwable error) {
        if (error == null && !(outcome instanceof RestoreOutcome.Unsteady)) {
            return done(outcome);
        }
        return orders.add(order).thenCompose(added -> {
            waiting.put(order.playerId(), new Due(order, Instant.now().plus(AFTER_JOIN)));
            return error == null ? done(outcome) : CompletableFuture.failedFuture(error);
        });
    }

    // --- Both -------------------------------------------------------------------

    /** This server has won the right to carry {@code order} out; the backup counts it already. */
    private CompletableFuture<RestoreOutcome> apply(RestoreOrder order, BackupService.Loaded backup, int attempt) {
        CompletableFuture<RestoreOutcome> result = scheduler
                .supplyOnMainThread(() -> players.capture(order.playerId(), BackupCause.RESTORE, order.requestedBy()))
                .thenCompose(before -> {
                    if (before.isEmpty()) {
                        return giveUp(order, backup);
                    }
                    return backups.save(before.get()).thenCompose(saved -> scheduler
                            .supplyOnMainThread(() -> players.replace(before.get(), backup, order.scope()))
                            .thenCompose(replaced -> switch (replaced) {
                                case DONE -> done(new RestoreOutcome.Applied(backup.summary(), order.scope(), undo(saved.backup(), backup),
                                        backup.contents().unreadable(order.scope())));
                                case CHANGED -> attempt < ATTEMPTS
                                        ? apply(order, backup, attempt + 1)
                                        : backups.unmarkRestored(backup.summary()).thenApply(ignored -> new RestoreOutcome.Unsteady());
                                case NOT_READY -> giveUp(order, backup);
                            }));
                });
        if (attempt > 1) {
            return result;
        }
        return result.handle((outcome, error) -> error == null ? done(outcome) : backups.unmarkRestored(backup.summary())
                .handle((ignored, second) -> CompletableFuture.<RestoreOutcome>failedFuture(error))
                .thenCompose(failed -> failed)).thenCompose(next -> next);
    }

    /** Restoring what the player carries anyway: the backup of before is the restored one itself, and undoes nothing. */
    private static BackupSummary undo(BackupSummary before, BackupService.Loaded restored) {
        return before != null && before.id() == restored.summary().id() ? null : before;
    }

    /** The player is not there (or not ready) any more: the restore waits for them instead. */
    private CompletableFuture<RestoreOutcome> giveUp(RestoreOrder order, BackupService.Loaded backup) {
        return backups.unmarkRestored(backup.summary())
                .thenCompose(ignored -> scheduler.supplyOnMainThread(() -> players.state(order.playerId())))
                .thenCompose(state -> queue(order, until(state)));
    }

    private CompletableFuture<RestoreOutcome> queue(RestoreOrder order, RestoreOutcome.Until until) {
        return orders.add(order).thenCompose(added -> {
            if (!added) {
                return orders.find(order.playerId())
                        .thenApply(other -> new RestoreOutcome.AlreadyWaiting(other.orElse(order)));
            }
            if (network.enabled() && (until == RestoreOutcome.Until.JOIN || until == RestoreOutcome.Until.OTHER_SERVER)) {
                network.publish(NETWORK_TOPIC, Map.of("player", order.playerId().toString()));
            }
            if (until == RestoreOutcome.Until.OTHER_SERVER) {
                return done(new RestoreOutcome.Waiting(order, until));
            }
            // They may have joined while the order was being stored - too late for onJoin to find it.
            return scheduler.supplyOnMainThread(() -> players.state(order.playerId())).thenApply(state -> {
                if (state != PlayerInventories.State.OFFLINE) {
                    Duration delay = until == RestoreOutcome.Until.JOIN ? AFTER_JOIN : Duration.ZERO;
                    waiting.put(order.playerId(), new Due(order, Instant.now().plus(delay)));
                }
                return new RestoreOutcome.Waiting(order, until);
            });
        });
    }

    private static RestoreOutcome.Until until(PlayerInventories.State state) {
        return switch (state) {
            case DEAD -> RestoreOutcome.Until.RESPAWN;
            case STAFF_MODE -> RestoreOutcome.Until.STAFF_MODE_LEFT;
            // READY: they came back this very moment - the same as joining.
            case OFFLINE, READY -> RestoreOutcome.Until.JOIN;
        };
    }

    private CompletableFuture<RestoreOutcome> exclusively(UUID playerId, Supplier<CompletableFuture<RestoreOutcome>> work) {
        if (!running.add(playerId)) {
            return done(new RestoreOutcome.Busy());
        }
        CompletableFuture<RestoreOutcome> result;
        try {
            result = work.get();
        } catch (RuntimeException e) {
            result = CompletableFuture.failedFuture(e);
        }
        return result.whenComplete((outcome, error) -> running.remove(playerId));
    }

    private static CompletableFuture<RestoreOutcome> done(RestoreOutcome outcome) {
        return CompletableFuture.completedFuture(outcome);
    }
}
