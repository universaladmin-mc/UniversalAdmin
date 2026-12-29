package dev.universaladmin.network;

import dev.universaladmin.network.NetworkRepository.MessageRow;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which messages of the shared table this server has handled already - each
 * one exactly once:
 *
 * <ul>
 *   <li>Every read goes back a little ({@link #from()}), because a message can
 *       become visible after one with a higher id; what was handled is
 *       remembered.</li>
 *   <li>What was in the table before this server started is not for it: the
 *       state it describes was just loaded, and a kick from three minutes ago
 *       must not hit a player who is back since.</li>
 *   <li>Some database servers count ids from 1 again after a restart with an
 *       empty table, see {@link #noticeReset}.</li>
 * </ul>
 */
final class MessageCursor {

    static final long LOOKBACK = 200L;
    private static final int MEMORY = 2000;

    /** The time as well: after the ids start over, the same id is another message. */
    private record Key(long id, Instant createdAt) {
    }

    /** Messages a server sent under a name it no longer uses. */
    private record Own(String source, long upToId) {
    }

    private final Set<Key> handled = new LinkedHashSet<>();
    private final List<Own> own = new ArrayList<>();
    private long newest = -1;
    /** The newest message at startup until the first read, then -1. */
    private long before = -1;

    /** Begins after {@code latestId}, the newest message there is right now. Only the first call counts. */
    synchronized void start(long latestId) {
        if (started()) {
            return;
        }
        newest = latestId;
        before = latestId;
    }

    synchronized boolean started() {
        return newest >= 0;
    }

    /** The highest id seen so far. */
    synchronized long newest() {
        return newest;
    }

    /** The id to read messages after. */
    synchronized long from() {
        return Math.max(0, newest - LOOKBACK);
    }

    /** What of the messages just read (after {@link #from()}, oldest first) is new. */
    synchronized List<MessageRow> accept(List<MessageRow> rows) {
        List<MessageRow> fresh = new ArrayList<>();
        for (MessageRow row : rows) {
            if (handled.add(new Key(row.id(), row.createdAt())) && row.id() > before && !isOwn(row)) {
                fresh.add(row);
            }
            newest = Math.max(newest, row.id());
        }
        before = -1;
        while (handled.size() > MEMORY) {
            handled.remove(handled.iterator().next());
        }
        return fresh;
    }

    /** This server used to be called {@code source}: what it sent up to {@code latestId} is not a message from another one. */
    synchronized void renamed(String source, long latestId) {
        own.add(new Own(source, latestId));
    }

    private boolean isOwn(MessageRow row) {
        return own.stream().anyMatch(sent -> sent.source().equals(row.source()) && row.id() <= sent.upToId());
    }

    /**
     * Compares with the newest id in the table: if it is lower than one that
     * was seen already, the ids started over and are read from the beginning.
     *
     * @param seen {@link #newest()} from before the table was asked - a message that arrived since is no sign of a reset
     */
    synchronized void noticeReset(long latestId, long seen) {
        if (latestId > 0 && latestId < seen) {
            newest = 0;
            own.clear();
        }
    }
}
