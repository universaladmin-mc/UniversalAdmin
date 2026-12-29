package dev.universaladmin.modules.moderation.notes;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionEvaluator;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

class NoteActionsTest {

    private final UUID owner = UUID.randomUUID();
    private final PlayerNoteRepository notes = mock(PlayerNoteRepository.class);
    private final ActionRegistry registry = new ActionRegistry();
    private final ActionExecutor executor;

    NoteActionsTest() {
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        executor = new ActionExecutor(registry, audit, Logger.getAnonymousLogger());
        registry.register(ActionDefinition.builder(new NoteActions.Remove(notes, executor)).build());
        when(notes.deleteById(anyLong())).thenReturn(CompletableFuture.completedFuture(null));
        when(notes.findById(7L)).thenReturn(CompletableFuture.completedFuture(Optional.of(
                new PlayerNote(7, owner, "Owner", null, "Console", "asked for a refund", Instant.now()))));
    }

    private ActionResult<PlayerNote> remove() {
        ActionContext helper = new ActionContext(
                Actor.player(UUID.randomUUID(), "Helper", PermissionEvaluator.allowAll()), Source.GUI);
        return executor.<Long, PlayerNote>execute(NoteActions.REMOVE, helper, 7L).join();
    }

    /** The input is only the note's number - whom it is about turns up on the way. */
    @Test
    void aGuardIsAskedAboutThePlayerTheNoteIsAbout() {
        executor.addGuard((context, action, player) -> owner.equals(player.playerId())
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.too-high")))
                : Optional.empty());

        assertInstanceOf(ActionResult.Failure.class, remove());

        verify(notes, never()).deleteById(anyLong());
    }

    @Test
    void withoutAnObjectionTheNoteIsDeleted() {
        assertInstanceOf(ActionResult.Success.class, remove());

        verify(notes).deleteById(7L);
    }
}
