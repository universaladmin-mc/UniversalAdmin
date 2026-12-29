package dev.universaladmin.modules.moderation.punishmentnotes;

import dev.universaladmin.modules.moderation.Punishment;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** Persistence for {@link PunishmentNote}s - see {@code JdbcPunishmentNoteRepository}. Notes are only ever added. */
public interface PunishmentNoteRepository {

    CompletableFuture<PunishmentNote> save(PunishmentNote note);

    /**
     * The {@code limit} newest notes on {@code punishment}, newest first.
     * Notes from before the punishment belong to another one that had its
     * number: a database whose punishments were emptied counts from 1 again.
     */
    CompletableFuture<List<PunishmentNote>> newest(Punishment punishment, int limit);
}
