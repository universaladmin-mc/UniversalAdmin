package dev.universaladmin.modules.moderation.punishmentnotes;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.notes.NoteActions;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

/** Writes a note on a punishment - the only way {@link PunishmentNote}s change. */
public final class AddPunishmentNoteAction implements Action<AddPunishmentNoteAction.Input, PunishmentNote> {

    public static final ActionId ID = ActionId.core("moderation.punishment.note");

    /** @param targetId who was punished, so that a guard can say whether the staff member has a say about them */
    public record Input(long punishment, UUID targetId, String targetName, String text) {

        public static Input on(Punishment punishment, String text) {
            // The audit log keeps the name, and an IP ban without a player is called like its address.
            return new Input(punishment.id(), punishment.targetId(),
                    punishment.withoutPlayer() ? "IP address" : PlayerNames.real(punishment.targetId(), punishment.targetLastKnownName()), text);
        }
    }

    private final PunishmentService punishments;
    private final PunishmentNoteRepository notes;

    public AddPunishmentNoteAction(PunishmentService punishments, PunishmentNoteRepository notes) {
        this.punishments = punishments;
        this.notes = notes;
    }

    /** With the permission of the notes about players: who may read those may read these. */
    public ActionDefinition<Input, PunishmentNote> definition(String module) {
        return ActionDefinition.builder(this)
                .permission(ModerationPermissions.NOTES)
                .module(module)
                .target(input -> Optional.of(ActionTarget.player(input.targetId(), input.targetName())))
                // They do not see the notes on their own punishment either.
                .forbidSelfTarget()
                .validator((context, input) -> objection(input.text() == null ? "" : input.text().trim()))
                .auditArgs(input -> List.of(input.punishment(), input.text()))
                .auditSummary(input -> "Wrote a note on punishment #" + input.punishment() + ": " + input.text())
                .build();
    }

    private static Optional<ValidationError> objection(String text) {
        if (text.isEmpty()) {
            return Optional.of(ValidationError.of(FailureReason.VALIDATION, MessageKey.of("moderation.notes.empty")));
        }
        return text.length() > NoteActions.MAX_LENGTH
                ? Optional.of(ValidationError.of(FailureReason.VALIDATION, MessageKey.of("moderation.notes.too-long"), NoteActions.MAX_LENGTH))
                : Optional.empty();
    }

    @Override
    public ActionId id() {
        return ID;
    }

    @Override
    public CompletableFuture<ActionResult<PunishmentNote>> execute(ActionContext context, Input input) {
        return punishments.findById(input.punishment()).thenCompose(found -> {
            if (found.filter(punishment -> punishment.targetId().equals(input.targetId())).isEmpty()) {
                return CompletableFuture.completedFuture(ActionResult.<PunishmentNote>failure(FailureReason.NOT_FOUND,
                        MessageKey.of("moderation.punishment.not-found"), Long.toString(input.punishment())));
            }
            return notes.save(new PunishmentNote(0, input.punishment(), context.actor().playerId(), context.actor().displayName(),
                            input.text().trim(), Instant.now()))
                    .thenApply(saved -> ActionResult.success(saved, MessageKey.of("moderation.punishment.note-added"),
                            Long.toString(saved.punishment())));
        });
    }
}
