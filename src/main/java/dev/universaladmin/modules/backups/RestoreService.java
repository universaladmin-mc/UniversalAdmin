package dev.universaladmin.modules.backups;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.ScopeKeys;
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
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;

/**
 * Gives backups back - at once, or as soon as the player can get it (ADR
 * 0030). Made so that nothing ever exists twice or is lost on the way:
 *
 * <ol>
 *   <li>One restore per player at a time, and at most one waiting. The
 *       right to carry one out is won in the database - by counting the
 *       restore on the backup, or by claiming the waiting order - so two
 *       staff members, or two servers, never both do.</li>
 *   <li>What the player carries is stored as a backup first.</li>
 *   <li>Everything is replaced in one tick, and only if the player still
 *       carries exactly what was stored. If they moved something meanwhile,
 *       step 2 is repeated - a few times, not for ever.</li>
 *   <li>If they left, died or entered staff mode meanwhile, the restore
 *       waits instead.</li>
 *   <li>A waiting order is removed after the player received it. That they
 *       did is saved together with their items, so a server that stops in
 *       between neither forgets the order nor carries it out twice.</li>
 * </ol>
 */
public final class RestoreService {

    /** The network message "there is a restore waiting for this player". */
    public static final String NETWORK_TOPIC = "backups.restore-waiting";

    /** How often one restore stores and compares what the player carries, tick after tick. */
    private static final int ATTEMPTS = 5;
    /** How often a waiting restore is tried after a join, and how long it rests in between. */
    static final int ROUNDS = 3;
    static final Duration BETWEEN_ROUNDS = Duration.ofSeconds(10);

    /**
     * @param expectedRestores the {@link BackupSummary#restores()} the staff member saw
     * @param expectedHandouts the {@link BackupSummary#handedOut()} they saw
     */
    public record Request(UUID playerId, String playerName, long backupId, RestoreScope scope, boolean onThisServer,
            int expectedRestores, int expectedHandouts, String by, UUID byId) {

        /** By the name whoever asks for it knows them by. */
        private PlayerRef player() {
            return new PlayerRef(playerId, playerName);
        }
    }

    private final BackupService backups;
    private final RestoreOrderRepository orders;
    private final PlayerInventories players;
    private final NetworkService network;
    private final Supplier<Duration> joinDelay;
    private final TaskScheduler scheduler;
    private final Logger logger;
    private final Set<UUID> running = ConcurrentHashMap.newKeySet();
    /** The waiting restores of players on this server. */
    private final Map<UUID, Due> waiting = new ConcurrentHashMap<>();

    /**
     * @param from   when the player can get it at the earliest
     * @param failed how often it did not work out since they joined
     */
    private record Due(RestoreOrder order, Instant from, int failed) {
    }

    /**
     * @param joinDelay how long a restore waits after its player joined. Staff mode gives the inventory back after a
     *                  crash, and plugins that synchronize inventories between servers load them, in the first moments
     *                  after the join - and would overwrite what was restored.
     */
    public RestoreService(BackupService backups, RestoreOrderRepository orders, PlayerInventories players,
            NetworkService network, Supplier<Duration> joinDelay, TaskScheduler scheduler, Logger logger) {
        this.backups = backups;
        this.orders = orders;
        this.players = players;
        this.network = network;
        this.joinDelay = joinDelay;
        this.scheduler = scheduler;
        this.logger = logger;
    }

    /** What this server was giving out when it stopped waits again. Once, when the module starts. */
    public CompletableFuture<Void> resume() {
        return orders.releaseAll(me()).exceptionally(error -> {
            logger.log(Level.WARNING, "Could not look for interrupted inventory restores", error);
            return null;
        });
    }

    private String me() {
        return ScopeKeys.server(network);
    }

    /** Whether something that happened on {@code server} happened here - always outside a network. */
    public boolean here(String server) {
        return server == null || !network.enabled() || server.equalsIgnoreCase(network.serverName());
    }

    public CompletableFuture<Optional<RestoreOrder>> waitingFor(UUID playerId) {
        return orders.find(playerId);
    }

    /** {@code false} if it is not waiting any more, or is being given out in this moment. */
    public CompletableFuture<Boolean> cancel(RestoreOrder order) {
        if (!running.add(order.playerId())) {
            return CompletableFuture.completedFuture(false);
        }
        Set<String> others = network.servers().stream().filter(server -> server.online() && !server.name().equals(network.serverName()))
                .map(server -> ScopeKeys.server(server.name())).collect(Collectors.toSet());
        return orders.remove(order, others).whenComplete((removed, error) -> running.remove(order.playerId()));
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
        if (summary.restores() != request.expectedRestores() || summary.handedOut() != request.expectedHandouts()) {
            return done(new RestoreOutcome.RestoredMeanwhile(summary));
        }
        String server = !network.enabled() ? null : request.onThisServer() ? network.serverName() : summary.place().server();
        RestoreOrder order = new RestoreOrder(request.playerId(), PlayerNames.real(request.playerId(), request.playerName()), summary.id(), request.scope(), server,
                request.by(), request.byId(), Instant.now().truncatedTo(ChronoUnit.MILLIS), request.playerName());
        if (!here(server)) {
            // The server it was taken on can read it for sure; whether this one can does not matter.
            return queue(request.player(), order, RestoreOutcome.Until.OTHER_SERVER);
        }
        if (!backup.contents().readable(request.scope())) {
            return done(new RestoreOutcome.Unreadable());
        }
        return scheduler.supplyOnMainThread(() -> players.state(request.player(), request.byId())).thenCompose(state -> {
            if (state != PlayerInventories.State.READY) {
                return queue(request.player(), order, until(state));
            }
            return backups.markRestored(summary, order.requestedBy()).thenCompose(mine -> mine
                    ? restoreNow(request.player(), order, backup)
                    : backups.find(summary.id()).thenApply(now -> new RestoreOutcome.RestoredMeanwhile(now.orElse(summary))));
        });
    }

    /** The backup counts this restore already - unless it does not happen. */
    private CompletableFuture<RestoreOutcome> restoreNow(PlayerRef asked, RestoreOrder order, BackupService.Loaded backup) {
        return give(order, backup, false).handle((outcome, error) -> {
            if (outcome instanceof RestoreOutcome.Applied) {
                return done(outcome);
            }
            CompletableFuture<Void> uncounted = backups.unmarkRestored(backup.summary());
            if (error != null) {
                return uncounted.handle((ignored, second) -> CompletableFuture.<RestoreOutcome>failedFuture(error)).thenCompose(failed -> failed);
            }
            return uncounted.thenCompose(ignored -> outcome instanceof RestoreOutcome.Waiting later
                    ? queue(asked, order, later.until()) : done(outcome));
        }).thenCompose(next -> next);
    }

    // --- A waiting restore ------------------------------------------------------

    /** Looks for a waiting restore of a player who just joined this server. */
    public CompletableFuture<Void> onJoin(UUID playerId) {
        return lookFor(playerId, joinDelay.get());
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
                waiting.put(playerId, new Due(order.get(), from, 0));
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

    /**
     * Carries out the restore waiting for {@code playerId}: {@link
     * RestoreOutcome.Applied}, {@link RestoreOutcome.GivenUp} once if it does
     * not work out, or anything else if there is nothing to tell anyone.
     * Never fails.
     */
    public CompletableFuture<RestoreOutcome> applyWaiting(UUID playerId) {
        return exclusively(playerId, () -> orders.find(playerId).thenCompose(found -> {
            if (found.isEmpty() || !here(found.get().server())) {
                waiting.remove(playerId);
                return done(new RestoreOutcome.NotFound());
            }
            return applyWaiting(found.get());
        }).handle((outcome, error) -> {
            if (error == null && !(outcome instanceof RestoreOutcome.Unsteady)) {
                return outcome;
            }
            return failed(playerId, error);
        }));
    }

    private CompletableFuture<RestoreOutcome> applyWaiting(RestoreOrder order) {
        return scheduler.supplyOnMainThread(() -> players.received(order)).thenCompose(received -> {
            if (received) {
                logger.info("Inventory backup #" + order.backupId() + " had reached " + order.playerName()
                        + " before the server stopped - it is not given out again.");
                return finish(order).thenApply(ignored -> new RestoreOutcome.NotFound());
            }
            return backups.load(order.backupId()).thenCompose(loaded -> applyWaiting(order, loaded.orElse(null)));
        });
    }

    private CompletableFuture<RestoreOutcome> applyWaiting(RestoreOrder order, BackupService.Loaded backup) {
        if (backup == null || !backup.contents().readable(order.scope())) {
            // Stays stored, so staff see it and can call it off; tried again at the next join.
            waiting.remove(order.playerId());
            logger.warning("The inventory restore waiting for " + order.playerName() + " cannot be carried out: backup #"
                    + order.backupId() + (backup == null ? " does not exist any more." : " cannot be read on this server."));
            return done(new RestoreOutcome.GivenUp(order, RestoreOutcome.Obstacle.UNREADABLE));
        }
        String me = me();
        return orders.claim(order, me).thenCompose(mine -> {
            if (!mine) {
                waiting.remove(order.playerId());
                return done(new RestoreOutcome.NotFound());
            }
            return give(order, backup, true).handle((outcome, error) -> {
                if (outcome instanceof RestoreOutcome.Applied) {
                    return finish(order).thenApply(ignored -> outcome);
                }
                return orders.release(order, me).handle((ignored, second) -> error == null
                        ? done(outcome) : CompletableFuture.<RestoreOutcome>failedFuture(error)).thenCompose(next -> next);
            }).thenCompose(next -> next);
        });
    }

    /** The player has received it. If that cannot be noted now, their own data knows at the next join. */
    private CompletableFuture<Void> finish(RestoreOrder order) {
        waiting.remove(order.playerId());
        return orders.finish(order, Instant.now()).handle((ignored, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Inventory backup #" + order.backupId() + " reached " + order.playerName()
                        + ", but still counts as waiting until they join again", error);
            }
            return null;
        });
    }

    /** It did not work out: another round in a moment, or not before the next join. */
    private RestoreOutcome failed(UUID playerId, Throwable error) {
        Due due = waiting.get(playerId);
        if (due == null) {
            if (error != null) {
                logger.log(Level.WARNING, "The inventory restore waiting for " + playerId + " failed", error);
            }
            return new RestoreOutcome.Unsteady();
        }
        int failed = due.failed() + 1;
        boolean givenUp = failed >= ROUNDS;
        logger.log(Level.WARNING, "The inventory restore waiting for " + due.order().playerName() + " (backup #" + due.order().backupId()
                + ") did not work out" + (error == null ? ": something in their inventory changes all the time" : "")
                + (givenUp ? ". It is tried again when they join the next time." : "."), error);
        if (givenUp) {
            waiting.remove(playerId, due);
            return new RestoreOutcome.GivenUp(due.order(),
                    error == null ? RestoreOutcome.Obstacle.UNSTEADY : RestoreOutcome.Obstacle.ERROR);
        }
        // Unless they left and joined again meanwhile.
        waiting.replace(playerId, due, new Due(due.order(), Instant.now().plus(BETWEEN_ROUNDS), failed));
        return new RestoreOutcome.Unsteady();
    }

    // --- Both -------------------------------------------------------------------

    /**
     * Gives the player {@code order}: {@link RestoreOutcome.Applied}, {@link
     * RestoreOutcome.Unsteady}, or {@link RestoreOutcome.Waiting} if they
     * cannot get it now. Leaves one backup of what they carried before if it
     * happened, and none if not. The caller has the right to do it.
     */
    private CompletableFuture<RestoreOutcome> give(RestoreOrder order, BackupService.Loaded backup, boolean waited) {
        AtomicReference<BackupService.Saved> before = new AtomicReference<>();
        return attempt(order, backup, waited, before, 1).handle((replaced, error) -> {
            if (error != null) {
                return backups.discard(before.get()).thenCompose(ignored -> CompletableFuture.<RestoreOutcome>failedFuture(error));
            }
            return switch (replaced) {
                case DONE -> backups.confirm(before.get()).thenApply(ignored -> (RestoreOutcome) new RestoreOutcome.Applied(
                        backup.summary(), order.scope(), undo(before.get().backup(), backup), backup.contents().unreadable(order.scope())));
                case CHANGED -> backups.discard(before.get()).thenApply(ignored -> (RestoreOutcome) new RestoreOutcome.Unsteady());
                case NOT_READY -> backups.discard(before.get())
                        .thenCompose(ignored -> scheduler.supplyOnMainThread(() -> players.state(order.playerId())))
                        .thenApply(state -> (RestoreOutcome) new RestoreOutcome.Waiting(order, until(state)));
            };
        }).thenCompose(next -> next);
    }

    private CompletableFuture<PlayerInventories.Replaced> attempt(RestoreOrder order, BackupService.Loaded backup, boolean waited,
            AtomicReference<BackupService.Saved> before, int number) {
        return scheduler.supplyOnMainThread(() -> players.capture(order.playerId(), BackupCause.RESTORE, order.requestedBy()))
                .thenCompose(carried -> {
                    if (carried.isEmpty()) {
                        return CompletableFuture.completedFuture(PlayerInventories.Replaced.NOT_READY);
                    }
                    return backups.saveBefore(carried.get(), before.get()).thenCompose(saved -> {
                        before.set(saved);
                        return scheduler.supplyOnMainThread(
                                () -> players.replace(carried.get(), backup, order.scope(), waited ? order : null)).exceptionallyCompose(error -> {
                                    // Something may be replaced already: then this backup is all there is of what they had.
                                    before.set(null);
                                    return backups.confirm(saved).thenCompose(ignored -> CompletableFuture.failedFuture(error));
                                });
                    }).thenCompose(replaced -> replaced == PlayerInventories.Replaced.CHANGED && number < ATTEMPTS
                            ? attempt(order, backup, waited, before, number + 1)
                            : CompletableFuture.completedFuture(replaced));
                });
    }

    /** Restoring what the player carries anyway: the backup of before is the restored one itself, and undoes nothing. */
    private static BackupSummary undo(BackupSummary before, BackupService.Loaded restored) {
        return before != null && before.id() == restored.summary().id() ? null : before;
    }

    private CompletableFuture<RestoreOutcome> queue(PlayerRef asked, RestoreOrder order, RestoreOutcome.Until until) {
        return orders.add(order).thenCompose(added -> {
            if (!added) {
                return orders.find(order.playerId())
                        .thenApply(other -> new RestoreOutcome.AlreadyWaiting(other.orElse(order)));
            }
            return scheduler.supplyOnMainThread(() -> {
                // Whom the staff member does not see is offline to them: it happens when they really join.
                boolean hidden = players.hidden(asked, order.requestedById());
                if (network.enabled() && !hidden && (until == RestoreOutcome.Until.JOIN || until == RestoreOutcome.Until.OTHER_SERVER)) {
                    network.publish(NETWORK_TOPIC, Map.of("player", order.playerId().toString()));
                }
                // They may have joined while the order was being stored - too late for onJoin to find it.
                if (until != RestoreOutcome.Until.OTHER_SERVER && !hidden
                        && players.state(order.playerId()) != PlayerInventories.State.OFFLINE) {
                    Duration delay = until == RestoreOutcome.Until.JOIN ? joinDelay.get() : Duration.ZERO;
                    waiting.put(order.playerId(), new Due(order, Instant.now().plus(delay), 0));
                }
                return new RestoreOutcome.Waiting(order, until);
            });
        });
    }

    /** What {@code order} waits for right now, as far as {@code viewer} may know. Main thread only. */
    public RestoreOutcome.Until waitsFor(RestoreOrder order, UUID viewer) {
        if (!here(order.server())) {
            return RestoreOutcome.Until.OTHER_SERVER;
        }
        return until(players.hidden(new PlayerRef(order.playerId(), order.playerName()), viewer) ? PlayerInventories.State.OFFLINE : players.state(order.playerId()));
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
