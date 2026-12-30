package dev.universaladmin.audit;

import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.ActorType;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.Nicks;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executor;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class DefaultAuditService implements AuditService {

    private static final Logger LOGGER = Logger.getLogger(DefaultAuditService.class.getName());

    private final AuditEventRepository repository;
    private final SettingsService settings;
    private final Supplier<String> serverName;
    private final Executor background;
    private final List<AuditListener> listeners = new CopyOnWriteArrayList<>();
    private volatile FailedSave failedSave;

    /** An entry that could not be saved. */
    public record FailedSave(Instant when, Throwable error) {
    }

    public DefaultAuditService(AuditEventRepository repository, SettingsService settings) {
        this(repository, settings, () -> null, Runnable::run);
    }

    /**
     * @param serverName in network mode the name of this server, stored with
     *                   every entry as {@code server} metadata (the database -
     *                   and with it the audit log - is shared by all servers);
     *                   {@code null} otherwise
     * @param background where listeners are told about an event that is not
     *                   stored - a stored one arrives on the database's thread
     */
    public DefaultAuditService(AuditEventRepository repository, SettingsService settings, Supplier<String> serverName,
            Executor background) {
        this.repository = repository;
        this.settings = settings;
        this.serverName = serverName;
        this.background = background;
    }

    @Override
    public CompletableFuture<Void> record(AuditEvent entry) {
        AuditEvent event = withServer(withRealNames(entry));
        if (!settings.get(CoreSettings.AUDIT_ENABLED)) {
            // No log on this server - but the action happened, and whoever
            // listens (a Discord channel) was set up for exactly that.
            if (!listeners.isEmpty()) {
                background.execute(() -> publish(event));
            }
            return CompletableFuture.completedFuture(null);
        }
        // Saved or not: the event is the same, only its id is missing. A
        // failure still reaches the caller, which logs it.
        return repository.save(event)
                .whenComplete((stored, error) -> failedSave = error == null ? null : new FailedSave(Instant.now(), error))
                .whenComplete((stored, error) -> publish(error == null ? stored : event))
                .thenAccept(stored -> { });
    }

    /**
     * The audit log names nicked players by their real name - whoever built
     * the entry may only have known the nick. The nick they had goes into the
     * metadata ({@code actor-nick}, {@code target-nick}), whichever of both
     * the entry came with.
     */
    private AuditEvent withRealNames(AuditEvent entry) {
        Actor actor = entry.actor();
        ActionTarget target = entry.target();
        Map<String, Object> metadata = new HashMap<>(entry.metadata());
        if (actor.type() == ActorType.PLAYER && actor.playerId() != null) {
            nick(actor.playerId()).ifPresent(nick -> metadata.put("actor-nick", nick));
            actor = new Actor(actor.type(), actor.playerId(), PlayerNames.real(actor.playerId(), actor.displayName()), actor.permissions());
        }
        if (target != null && ActionTarget.PLAYER_TYPE.equals(target.type()) && target.playerId() != null) {
            nick(target.playerId()).ifPresent(nick -> metadata.put("target-nick", nick));
            if (target.displayName() != null) {
                target = new ActionTarget(target.type(), target.id(), PlayerNames.real(target.playerId(), target.displayName()));
            }
        }
        if (metadata.equals(entry.metadata())) {
            return entry;
        }
        return new AuditEvent(entry.id(), entry.timestamp(), actor, entry.type(), entry.module(), target,
                entry.source(), entry.success(), entry.reason(), entry.oldValue(), entry.newValue(), entry.world(),
                entry.position(), entry.summary(), metadata, entry.correlationId());
    }

    private static Optional<String> nick(UUID playerId) {
        return UniversalAdminProvider.find().flatMap(platform -> platform.services().get(Nicks.class))
                .flatMap(nicks -> nicks.kept(playerId)).map(Nicks.Nick::name);
    }

    private AuditEvent withServer(AuditEvent entry) {
        String server = serverName.get();
        if (server == null || entry.metadata().containsKey("server")) {
            return entry;
        }
        Map<String, Object> metadata = new HashMap<>(entry.metadata());
        metadata.put("server", server);
        return new AuditEvent(entry.id(), entry.timestamp(), entry.actor(), entry.type(), entry.module(), entry.target(),
                entry.source(), entry.success(), entry.reason(), entry.oldValue(), entry.newValue(), entry.world(),
                entry.position(), entry.summary(), metadata, entry.correlationId());
    }

    /**
     * The last entry, if it could not be saved. Almost everything staff do
     * leaves one, so it tells how it went the last time the database had to
     * keep something.
     */
    public Optional<FailedSave> failedSave() {
        return Optional.ofNullable(failedSave);
    }

    @Override
    public void subscribe(AuditListener listener) {
        listeners.add(listener);
    }

    @Override
    public void unsubscribe(AuditListener listener) {
        listeners.remove(listener);
    }

    private void publish(AuditEvent event) {
        for (AuditListener listener : listeners) {
            try {
                listener.onAuditEvent(event);
            } catch (RuntimeException e) {
                LOGGER.log(Level.WARNING, "Audit listener " + listener.getClass().getName() + " threw", e);
            }
        }
    }

    @Override
    public CompletableFuture<AuditPage> query(AuditQuery query) {
        return repository.query(query);
    }

    @Override
    public CompletableFuture<AuditSlice> newest(AuditQuery query, Long beforeId) {
        return repository.newest(query, beforeId);
    }

    @Override
    public CompletableFuture<List<AuditEvent>> recent(int limit) {
        return repository.recent(limit);
    }

    @Override
    public CompletableFuture<Optional<AuditEvent>> findById(Long id) {
        return repository.findById(id);
    }

    @Override
    public CompletableFuture<Integer> cleanupExpired() {
        int retentionDays = settings.get(CoreSettings.AUDIT_RETENTION_DAYS);
        if (retentionDays <= 0) {
            // 0 = unlimited retention, see CoreSettings#AUDIT_RETENTION_DAYS.
            return CompletableFuture.completedFuture(0);
        }
        Instant cutoff = Instant.now().minus(retentionDays, ChronoUnit.DAYS);
        return repository.deleteOlderThan(cutoff);
    }
}
