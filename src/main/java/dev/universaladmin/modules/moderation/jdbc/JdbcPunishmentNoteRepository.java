package dev.universaladmin.modules.moderation.jdbc;

import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNote;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNoteRepository;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.storage.StorageException;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import javax.sql.DataSource;

/** JDBC {@link PunishmentNoteRepository} over {@code ua_punishment_notes}; every call runs off the main thread. */
public final class JdbcPunishmentNoteRepository implements PunishmentNoteRepository {

    /** The clocks of the servers of a network are not all the same: a note can seem older than its punishment. */
    private static final Duration CLOCK_DIFFERENCE = Duration.ofMinutes(10);

    private final DataSource dataSource;
    private final TaskScheduler scheduler;

    public JdbcPunishmentNoteRepository(DataSource dataSource, TaskScheduler scheduler) {
        this.dataSource = dataSource;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<PunishmentNote> save(PunishmentNote note) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "INSERT INTO ua_punishment_notes (punishment_id, author_id, author_name, note, created_at) VALUES (?, ?, ?, ?, ?)",
                            Statement.RETURN_GENERATED_KEYS)) {
                statement.setLong(1, note.punishment());
                statement.setString(2, note.authorId() == null ? null : note.authorId().toString());
                statement.setString(3, note.authorName());
                statement.setString(4, note.text());
                statement.setLong(5, note.createdAt().toEpochMilli());
                statement.executeUpdate();
                try (ResultSet keys = statement.getGeneratedKeys()) {
                    return keys.next() ? note.withId(keys.getLong(1)) : note;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to save a note on punishment " + note.punishment(), e);
            }
        });
    }

    @Override
    public CompletableFuture<List<PunishmentNote>> newest(Punishment punishment, int limit) {
        return scheduler.supplyAsync(() -> {
            try (Connection connection = dataSource.getConnection();
                    PreparedStatement statement = connection.prepareStatement(
                            "SELECT * FROM ua_punishment_notes WHERE punishment_id = ? AND created_at >= ? ORDER BY id DESC LIMIT ?")) {
                statement.setLong(1, punishment.id());
                statement.setLong(2, punishment.createdAt().minus(CLOCK_DIFFERENCE).toEpochMilli());
                statement.setInt(3, limit);
                try (ResultSet row = statement.executeQuery()) {
                    List<PunishmentNote> notes = new ArrayList<>();
                    while (row.next()) {
                        String author = row.getString("author_id");
                        notes.add(new PunishmentNote(row.getLong("id"), row.getLong("punishment_id"),
                                author == null ? null : UUID.fromString(author), row.getString("author_name"),
                                row.getString("note"), Instant.ofEpochMilli(row.getLong("created_at"))));
                    }
                    return notes;
                }
            } catch (SQLException e) {
                throw new StorageException("Failed to read the notes on punishment " + punishment.id(), e);
            }
        });
    }
}
