package dev.universaladmin.modules.moderation;

import dev.universaladmin.status.MuteKind;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Predicate;
import java.util.function.Supplier;
import java.util.stream.Stream;

/**
 * Application service for the Moderation module - the layer between
 * frontends (actions/GUI) and {@link PunishmentRepository}. "What does it
 * mean to issue/revoke a punishment" business logic lives here, not in the
 * {@code Action} classes that call it or the join/chat listeners that query it.
 */
public final class PunishmentService {

    /** What {@link #unban} lifts. */
    public static final Set<PunishmentType> BANS = Set.of(PunishmentType.BAN, PunishmentType.TEMP_BAN, PunishmentType.IP_BAN);
    /** What {@link #unmute} lifts. */
    public static final Set<PunishmentType> MUTES = Set.of(PunishmentType.MUTE, PunishmentType.TEMP_MUTE);
    /** More punishments of one kind than anybody has in force at once. */
    private static final int ALL_IN_FORCE = 1000;

    private final PunishmentRepository repository;
    private final Supplier<String> server;

    public PunishmentService(PunishmentRepository repository) {
        this(repository, () -> null);
    }

    /** @param server the name of this server in a network, to be written down with every punishment, or {@code null} */
    public PunishmentService(PunishmentRepository repository, Supplier<String> server) {
        this.repository = repository;
        this.server = server;
    }

    /** Persists a new punishment. {@code expiresAt == null} means permanent. */
    public CompletableFuture<Punishment> issue(
            PunishmentType type, UUID targetId, String targetLastKnownName, String targetIp,
            UUID actorId, String actorName, String reason, Instant expiresAt) {
        return issue(type, targetId, targetLastKnownName, targetIp, actorId, actorName, reason, expiresAt, null);
    }

    /** Like {@link #issue(PunishmentType, UUID, String, String, UUID, String, String, Instant)}, tagged with a punishment template ({@code null} = none). */
    public CompletableFuture<Punishment> issue(
            PunishmentType type, UUID targetId, String targetLastKnownName, String targetIp,
            UUID actorId, String actorName, String reason, Instant expiresAt, String template) {
        return issue(type, targetId, targetLastKnownName, targetIp, actorId, actorName, reason, expiresAt, template, MuteKind.FULL);
    }

    /** Like {@link #issue(PunishmentType, UUID, String, String, UUID, String, String, Instant, String)}, a mute of {@code muteKind}. */
    public CompletableFuture<Punishment> issue(
            PunishmentType type, UUID targetId, String targetLastKnownName, String targetIp,
            UUID actorId, String actorName, String reason, Instant expiresAt, String template, MuteKind muteKind) {
        return repository.save(Punishment.issue(type, targetId, targetLastKnownName, targetIp, actorId, actorName, reason, expiresAt,
                template, muteKind).issuedOn(server.get()));
    }

    /** Records a kick for history - see {@link Punishment#kick}. Kicking the live player is the action's own responsibility. */
    public CompletableFuture<Punishment> recordKick(
            UUID targetId, String targetLastKnownName, UUID actorId, String actorName, String reason) {
        return recordKick(targetId, targetLastKnownName, actorId, actorName, reason, null);
    }

    /** Like {@link #recordKick(UUID, String, UUID, String, String)}, tagged with a punishment template ({@code null} = none). */
    public CompletableFuture<Punishment> recordKick(
            UUID targetId, String targetLastKnownName, UUID actorId, String actorName, String reason, String template) {
        return repository.save(Punishment.kick(targetId, targetLastKnownName, actorId, actorName, reason, template).issuedOn(server.get()));
    }

    /**
     * Every punishment of {@code targetId} issued with a template (any), newest
     * first - what template escalation counts, see
     * {@link dev.universaladmin.modules.moderation.templates.PunishmentTemplateService}.
     */
    public CompletableFuture<List<Punishment>> templateHistory(UUID targetId) {
        return repository.findWithTemplate(targetId);
    }

    /** The {@code limit} newest punishment numbers, newest first. */
    public CompletableFuture<List<Long>> newestNumbers(int limit) {
        return repository.newestIds(limit);
    }

    /** The currently-in-force ban (permanent or temp) for {@code targetId}, if any - the join-check query. */
    public CompletableFuture<Optional<Punishment>> activeBan(UUID targetId) {
        return repository.findActiveBan(targetId, Instant.now());
    }

    /** The currently-in-force IP ban for {@code ip}, if any - the other half of the join check. */
    public CompletableFuture<Optional<Punishment>> activeIpBan(String ip) {
        return repository.findActiveIpBan(ip, Instant.now());
    }

    /** The ban in force that was issued to {@code targetId}, an IP ban included - for "is this player banned?", not for the join check. */
    public CompletableFuture<Optional<Punishment>> activeBanOfAnyKind(UUID targetId) {
        return repository.findByQuery(new PunishmentQuery(targetId, BANS, true, 1)).thenApply(bans -> bans.stream().findFirst());
    }

    /** The currently-in-force mute for {@code targetId} of any kind, if any. */
    public CompletableFuture<Optional<Punishment>> activeMute(UUID targetId) {
        return repository.findActiveMute(targetId, Instant.now());
    }

    /** Every mute in force for {@code targetId}, newest first. */
    public CompletableFuture<List<Punishment>> activeMutes(UUID targetId) {
        return repository.findActiveMutes(targetId, Instant.now());
    }

    /** The mute that silences {@code targetId} in the text chat, if any - the chat-check query. */
    public CompletableFuture<Optional<Punishment>> activeChatMute(UUID targetId) {
        return activeMutes(targetId).thenApply(mutes -> covering(mutes, MuteKind::coversChat));
    }

    /** The mute that silences {@code targetId} in a voice chat, if any. */
    public CompletableFuture<Optional<Punishment>> activeVoiceMute(UUID targetId) {
        return activeMutes(targetId).thenApply(mutes -> covering(mutes, MuteKind::coversVoice));
    }

    /** The first of {@code mutes} whose kind passes {@code covers}, a full mute before any other. */
    public static Optional<Punishment> covering(List<Punishment> mutes, Predicate<MuteKind> covers) {
        return mutes.stream()
                .filter(mute -> covers.test(mute.muteKind()))
                .min(Comparator.comparing((Punishment mute) -> mute.muteKind() != MuteKind.FULL));
    }

    /** The currently-in-force freeze for {@code targetId}, if any - the freeze-enforcement listeners' query. */
    public CompletableFuture<Optional<Punishment>> activeFreeze(UUID targetId) {
        return repository.findActiveFreeze(targetId, Instant.now());
    }

    /** Everything of {@code types} that is in force for {@code targetId} - what lifting them would lift. */
    public CompletableFuture<List<Punishment>> inForce(UUID targetId, Set<PunishmentType> types) {
        return repository.findByQuery(new PunishmentQuery(targetId, types, true, ALL_IN_FORCE));
    }

    /**
     * What keeps the player of {@code lifted} banned, muted or frozen now
     * that this one is lifted: the others of {@code types}, and for an IP
     * ban whatever else bans that address. Newest first.
     */
    public CompletableFuture<List<Punishment>> stillInForce(Punishment lifted, Set<PunishmentType> types) {
        CompletableFuture<List<Punishment>> others = inForce(lifted.targetId(), types);
        return lifted.type() != PunishmentType.IP_BAN || lifted.targetIp() == null ? others
                : others.thenCombine(activeIpBan(lifted.targetIp()), (own, onAddress) -> onAddress
                        .filter(ban -> own.stream().noneMatch(one -> one.id() == ban.id()))
                        .map(ban -> Stream.concat(own.stream(), Stream.of(ban)).toList()).orElse(own));
    }

    /** Lifts everything of {@code types} that is in force for {@code targetId}. */
    public CompletableFuture<List<Punishment>> lift(UUID targetId, Set<PunishmentType> types, String revokedBy) {
        return repository.revokeActiveByTarget(targetId, types, Instant.now(), revokedBy);
    }

    /** Lifts exactly the punishment with this number - empty if it was already lifted or never existed. */
    public CompletableFuture<Optional<Punishment>> liftOne(long number, String revokedBy) {
        return repository.revokeById(number, Instant.now(), revokedBy);
    }

    /** Revokes every currently-active BAN/TEMP_BAN/IP_BAN row for {@code targetId}. */
    public CompletableFuture<List<Punishment>> unban(UUID targetId, String revokedBy) {
        return lift(targetId, BANS, revokedBy);
    }

    /** Revokes every currently-active MUTE/TEMP_MUTE row for {@code targetId}. */
    public CompletableFuture<List<Punishment>> unmute(UUID targetId, String revokedBy) {
        return lift(targetId, MUTES, revokedBy);
    }

    /** Revokes the currently-active FREEZE for {@code targetId}, if any. */
    public CompletableFuture<List<Punishment>> unfreeze(UUID targetId, String revokedBy) {
        return lift(targetId, Set.of(PunishmentType.FREEZE), revokedBy);
    }

    /** Revokes exactly one warning by id - empty if it was already removed or never existed. */
    public CompletableFuture<Optional<Punishment>> removeWarn(long warnId, String revokedBy) {
        return liftOne(warnId, revokedBy);
    }

    /** How many there are, whatever {@link PunishmentQuery#limit} says. */
    public CompletableFuture<Integer> count(PunishmentQuery query) {
        return repository.count(query);
    }

    /** Backs the punishment list: one page of it. */
    public CompletableFuture<List<Punishment>> history(PunishmentQuery query) {
        return repository.findByQuery(query);
    }

    public CompletableFuture<Optional<Punishment>> findById(long id) {
        return repository.findById(id);
    }

    /** Housekeeping sweep - flips {@code active} to {@code false} for every overdue row; returns the count affected. */
    public CompletableFuture<Integer> expireOverdue() {
        return repository.expireOverdue(Instant.now());
    }
}
