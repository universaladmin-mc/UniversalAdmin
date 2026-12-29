package dev.universaladmin.modules.notices;

import java.time.Instant;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Storage of what waits for a player. Several servers write to it at once; every change is safe to come in any order. */
public interface NoticeRepository {

    /** Writes down that {@code notice} waits - nothing, if there already is a line for it. */
    CompletableFuture<Void> add(NoticeRecord notice);

    /** Writes down that {@code notice} was seen at the time in it, whether or not there is a line for it. */
    CompletableFuture<Void> seen(NoticeRecord notice);

    /** What {@code playerId} has not seen of what happened since {@code since}, newest first. */
    CompletableFuture<List<NoticeRecord>> findWaiting(UUID playerId, Instant since, int limit);

    /**
     * Marks {@code notices} as seen at {@code at}, before they are shown.
     *
     * @return those nobody marked in the meantime - only these may be shown
     */
    CompletableFuture<List<NoticeRecord>> claim(List<NoticeRecord> notices, Instant at);

    /** Undoes a {@link #claim} at {@code at}: the player was gone before they could be shown anything. */
    CompletableFuture<Void> release(List<NoticeRecord> notices, Instant at);

    CompletableFuture<Void> confirm(List<NoticeRecord> notices, Instant at);

    CompletableFuture<List<NoticeRecord>> find(String kind, Collection<Long> refs);

    CompletableFuture<Void> delete(List<NoticeRecord> notices);

    CompletableFuture<Void> deleteOlderThan(Instant happenedBefore);
}
