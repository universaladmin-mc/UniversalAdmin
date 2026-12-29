package dev.universaladmin.notice;

import java.time.Instant;
import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * What a player should hear about although they were not there when it
 * happened: a warning, the end of their report. Whoever has something of the
 * kind says so here and shows it to a player who is online as before; the
 * notices module tells the others the next time they are there, once, on
 * whichever server of a network they join.
 *
 * <p>Looked up through the {@link dev.universaladmin.core.ServiceRegistry} -
 * without it nothing waits, and everything else works as it is. Safe to call
 * from any thread.
 */
public interface PlayerNotices {

    /** Where the texts of {@code source.kind()} come from; the notices of a kind without a source wait on. */
    void register(NoticeSource source);

    void unregister(NoticeSource source);

    /**
     * Something happened that {@code playerId} should hear about. Say so for
     * everybody, online or not: {@link #told} takes it back, in whichever
     * order the two arrive.
     *
     * @param ref what it is about within {@code kind}, e.g. the number of the punishment
     */
    void happened(String kind, long ref, UUID playerId, Instant happenedAt);

    /**
     * {@code playerId} is on this server and was just told directly. Counts
     * as seen - unless they have only just joined and not moved yet: whoever
     * is still typing a password reads nothing else, so they are told again.
     */
    void told(String kind, long ref, UUID playerId, Instant happenedAt);

    /** What is known about {@code refs}; nothing for one from before there were notices. */
    CompletableFuture<Map<Long, NoticeReceipt>> receipts(String kind, Collection<Long> refs);
}
