package dev.universaladmin.modules.moderation.punishmentnotes;

import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Persistence for {@link PunishmentNote}s - see {@code JdbcPunishmentNoteRepository}. Notes are only ever added. */
public interface PunishmentNoteRepository {

    CompletableFuture<PunishmentNote> save(PunishmentNote note);

    /** The {@code limit} newest notes on the punishment with the number {@code punishment}, newest first. */
    CompletableFuture<List<PunishmentNote>> newest(long punishment, int limit);
}
