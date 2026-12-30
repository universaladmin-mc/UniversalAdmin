package dev.universaladmin.modules.moderation.notes;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Adding and removing staff notes - the only two ways notes change. */
public final class NoteActions {

    public static final ActionId ADD = ActionId.core("moderation.notes.add");
    public static final ActionId REMOVE = ActionId.core("moderation.notes.remove");

    /** Longest note accepted; longer input is rejected rather than silently cut. */
    public static final int MAX_LENGTH = 512;

    private NoteActions() {
    }

    /** @param text the note, as typed */
    public record AddInput(UUID targetId, String targetName, String text) {
    }

    /** Adds a note about a player. */
    public static final class Add implements Action<AddInput, PlayerNote> {

        private final PlayerNoteRepository notes;
        private final NoteAccess access;

        public Add(PlayerNoteRepository notes, NoteAccess access) {
            this.notes = notes;
            this.access = access;
        }

        @Override
        public ActionId id() {
            return ADD;
        }

        @Override
        public CompletableFuture<ActionResult<PlayerNote>> execute(ActionContext context, AddInput input) {
            if (access.isRefused(input.targetId(), context.actor().playerId())) {
                return CompletableFuture.completedFuture(
                        ActionResult.failure(FailureReason.NOT_PERMITTED, MessageKey.of("moderation.notes.about-yourself")));
            }
            PlayerNote note = new PlayerNote(0, input.targetId(), PlayerNames.real(input.targetId(), input.targetName()), context.actor().playerId(),
                    context.actor().displayName(), input.text().trim(), Instant.now());
            return notes.save(note).thenApply(saved -> ActionResult.success(saved, MessageKey.of("moderation.notes.added"),
                    context.nameFor(saved.targetId(), saved.targetName()), Long.toString(saved.id())));
        }
    }

    /** Deletes a note by id. Result: the deleted note. */
    public static final class Remove implements Action<Long, PlayerNote> {

        private final PlayerNoteRepository notes;
        private final ActionExecutor executor;
        private final NoteAccess access;

        public Remove(PlayerNoteRepository notes, ActionExecutor executor, NoteAccess access) {
            this.notes = notes;
            this.executor = executor;
            this.access = access;
        }

        @Override
        public ActionId id() {
            return REMOVE;
        }

        @Override
        public CompletableFuture<ActionResult<PlayerNote>> execute(ActionContext context, Long id) {
            return notes.findById(id).thenCompose(found -> {
                // One about themselves is none they know of - "that is about you" would tell them.
                if (found.isEmpty() || access.isRefused(found.get().targetId(), context.actor().playerId())) {
                    return CompletableFuture.completedFuture(ActionResult.<PlayerNote>failure(
                            FailureReason.NOT_FOUND, MessageKey.of("moderation.notes.not-found"), String.valueOf(id)));
                }
                PlayerNote note = found.get();
                // Whom the note is about is only known now, so the guards are asked here and not before the action.
                Optional<ActionResult.Failure<PlayerNote>> objection =
                        executor.<PlayerNote>objection(context, REMOVE, ActionTarget.player(note.targetId(), note.targetName()))
                                .or(() -> objectionOfAuthor(context, note));
                if (objection.isPresent()) {
                    return CompletableFuture.completedFuture(objection.get());
                }
                return notes.deleteById(id).thenApply(ignored -> ActionResult.success(note, MessageKey.of("moderation.notes.removed"),
                        Long.toString(note.id()), context.nameFor(note.targetId(), note.targetName())));
            });
        }

        /** Removing a note undoes what its author did - or a helper could remove what an admin wrote about them. */
        private Optional<ActionResult.Failure<PlayerNote>> objectionOfAuthor(ActionContext context, PlayerNote note) {
            return note.authorId() == null ? Optional.empty()
                    : executor.undoObjection(context, REMOVE, ActionTarget.player(note.authorId(), note.authorName()));
        }
    }
}
