package dev.universaladmin.network;

import java.time.Duration;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/**
 * Storage of network mode - see {@link NetworkSchemaMigration}. Every server
 * writes only its own server row and its own players; everyone reads
 * everything. All methods run off the main thread.
 */
public interface NetworkRepository {

    /** One server's heartbeat. */
    record ServerRow(String name, int onlinePlayers, int maxPlayers, double tps, String version, Instant startedAt, Instant lastSeen) {
    }

    /** One player and the server they are on; {@code joinedAt} in database time, {@code vanished} on that server. */
    record PlayerRow(UUID playerId, String name, String server, Instant joinedAt, boolean vanished) {

        public PlayerRow {
            joinedAt = joinedAt.truncatedTo(ChronoUnit.MILLIS); // as the table has it
        }

        public PlayerRow(UUID playerId, String name, String server, Instant joinedAt) {
            this(playerId, name, server, joinedAt, false);
        }
    }

    /** One message on the channel between the servers. */
    record MessageRow(long id, Instant createdAt, String source, String target, String topic, String payload) {
    }

    /**
     * Writes this server's heartbeat and that {@code players} are on it, and
     * nobody else, in one go. Whoever has joined another server after this
     * one stays there: this server has not noticed yet that they left.
     * What one server reports has to be written in the order it happened.
     */
    CompletableFuture<Void> heartbeat(ServerRow server, Collection<PlayerRow> players);

    /** Removes {@code server} and its players (shutdown, or a stale entry). */
    CompletableFuture<Void> removeServer(String server);

    CompletableFuture<List<ServerRow>> servers();

    CompletableFuture<List<PlayerRow>> players();

    /** Stores a message; {@code target == null} means "every server". */
    CompletableFuture<Void> publish(String source, String target, String topic, String payload, Instant createdAt);

    /** The id of the newest message, {@code 0} if there is none. */
    CompletableFuture<Long> latestMessageId();

    /** Messages for {@code server} (addressed to it or to everyone, not sent by it) with an id above {@code afterId}, oldest first. */
    CompletableFuture<List<MessageRow>> messagesSince(long afterId, String server, int limit);

    /**
     * How far the database server's clock is ahead of this server's (negative:
     * behind). Times the servers compare with each other are in database time -
     * their own clocks may differ.
     */
    CompletableFuture<Duration> clockOffset();

    /** Deletes messages older than {@code before}. */
    CompletableFuture<Integer> pruneMessages(Instant before);
}
