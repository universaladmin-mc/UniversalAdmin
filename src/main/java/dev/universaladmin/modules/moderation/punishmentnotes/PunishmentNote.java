package dev.universaladmin.modules.moderation.punishmentnotes;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * What staff wrote down about one punishment: what happened, where the
 * recording is. Only for staff with {@code universaladmin.moderation.notes},
 * never shown to the player. It stays as it was written: there is no editing
 * and no deleting, so that it can be relied on when somebody appeals.
 *
 * @param id         database id; {@code 0} until saved
 * @param punishment the number of the punishment
 * @param authorId   {@code null} when written from the console
 */
public record PunishmentNote(long id, long punishment, UUID authorId, String authorName, String text, Instant createdAt) {

    public PunishmentNote {
        Objects.requireNonNull(authorName, "authorName");
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(createdAt, "createdAt");
    }

    public PunishmentNote withId(long newId) {
        return new PunishmentNote(newId, punishment, authorId, authorName, text, createdAt);
    }
}
