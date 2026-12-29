package dev.universaladmin.modules.notices;

import dev.universaladmin.notice.NoticeReceipt;
import java.time.Instant;
import java.util.UUID;

/** One line of {@code ua_player_notices}: what a player should hear about, and whether they have. */
public record NoticeRecord(String kind, long ref, UUID playerId, Instant happenedAt, NoticeReceipt receipt) {

    /** Nobody has seen it yet. */
    public static NoticeRecord waiting(String kind, long ref, UUID playerId, Instant happenedAt) {
        return new NoticeRecord(kind, ref, playerId, happenedAt, new NoticeReceipt(null, null));
    }

    /** About the same thing, whatever is known of it. */
    boolean sameAs(NoticeRecord other) {
        return kind.equals(other.kind) && ref == other.ref;
    }

    public NoticeRecord seen(Instant at) {
        return new NoticeRecord(kind, ref, playerId, happenedAt, new NoticeReceipt(at, null));
    }
}
