package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.modules.chat.protection.detect.Similarity;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Iterator;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * What each player wrote in the last minutes, for the rules about repeated
 * and too many messages. In memory and per server. Survives leaving the
 * server - reconnecting is no way around slowing down - and is emptied by
 * {@link #forgetBefore}.
 *
 * <p>Only messages that were sent count. A blocked one does not extend the
 * block: whoever waits as long as they are told can write again.
 */
final class MessageHistory {

    private static final int MAX_PER_PLAYER = 50;

    private record Sent(Instant at, String recipient, String essence) {
    }

    private final Map<UUID, Deque<Sent>> players = new ConcurrentHashMap<>();

    /** @param recipient whom it was for; empty for everybody */
    void sent(UUID playerId, String recipient, String essence, Instant now) {
        players.compute(playerId, (id, known) -> {
            Deque<Sent> messages = known == null ? new ArrayDeque<>() : known;
            synchronized (messages) {
                messages.addLast(new Sent(now, recipient, essence));
                if (messages.size() > MAX_PER_PLAYER) {
                    messages.removeFirst();
                }
            }
            return messages;
        });
    }

    /** How many messages the player sent in the last {@code within}. */
    int count(UUID playerId, Duration within, Instant now) {
        return count(playerId, within, now, null, null, 100);
    }

    /** How many of them went to {@code recipient} and were {@code essence}, or at least {@code percent} the same. */
    int count(UUID playerId, Duration within, Instant now, String recipient, String essence, int percent) {
        Deque<Sent> messages = players.get(playerId);
        if (messages == null) {
            return 0;
        }
        Instant since = now.minus(within);
        int count = 0;
        synchronized (messages) {
            for (Iterator<Sent> newest = messages.descendingIterator(); newest.hasNext(); ) {
                Sent message = newest.next();
                if (message.at().isBefore(since)) {
                    break;
                }
                if (essence == null || recipient.equals(message.recipient()) && Similarity.sameMessage(essence, message.essence(), percent)) {
                    count++;
                }
            }
        }
        return count;
    }

    void forgetBefore(Instant cutoff) {
        for (UUID playerId : players.keySet()) {
            players.computeIfPresent(playerId, (id, messages) -> {
                synchronized (messages) {
                    messages.removeIf(message -> message.at().isBefore(cutoff));
                    return messages.isEmpty() ? null : messages;
                }
            });
        }
    }
}
