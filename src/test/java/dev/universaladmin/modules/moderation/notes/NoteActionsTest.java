package dev.universaladmin.modules.moderation.notes;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.module.BuiltInModules;
import dev.universaladmin.permission.PermissionEvaluator;
import java.io.IOException;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

class NoteActionsTest {

    private final UUID owner = UUID.randomUUID();
    private final PlayerNoteRepository notes = mock(PlayerNoteRepository.class);
    private final ActionRegistry registry = new ActionRegistry();
    private final ActionExecutor executor;

    NoteActionsTest() {
        AuditService audit = mock(AuditService.class);
        when(audit.record(any())).thenReturn(CompletableFuture.completedFuture(null));
        executor = new ActionExecutor(registry, audit, Logger.getAnonymousLogger());
        registry.register(ActionDefinition.builder(new NoteActions.Remove(notes, executor, new NoteAccess(staff -> false))).build());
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

    /** A helper could otherwise remove what an admin wrote about them - about oneself no guard is asked. */
    @Test
    void aGuardIsAskedAboutTheAuthorToo() {
        UUID admin = UUID.randomUUID();
        when(notes.findById(7L)).thenReturn(CompletableFuture.completedFuture(Optional.of(
                new PlayerNote(7, UUID.randomUUID(), "Helper", admin, "Mia", "gives items to friends", Instant.now()))));
        executor.addGuard(new ActionGuard() {
            @Override
            public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget player) {
                return Optional.empty();
            }

            @Override
            public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
                assertEquals(ActionTarget.player(admin, "Mia"), issuer);
                return Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.refused.undo")));
            }
        });

        assertEquals("ranks.refused.undo", assertInstanceOf(ActionResult.Failure.class, remove()).messageKey().value());

        verify(notes, never()).deleteById(anyLong());
    }

    /** Whoever deletes a note could otherwise make it disappear without a trace. */
    @Test
    void theAuditLogKeepsTheTextOfADeletedNote(@TempDir Path dataFolder) throws ReflectiveOperationException, IOException {
        BuiltInModules modules = new BuiltInModules(dataFolder);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            modules.enable(bukkit);
        }
        ActionDefinition<Long, PlayerNote> remove = modules.actions().<Long, PlayerNote>get(NoteActions.REMOVE).orElseThrow();
        PlayerNote note = new PlayerNote(7, UUID.randomUUID(), "Helper", UUID.randomUUID(), "Mia", "gives items to friends", Instant.now());

        AuditDetails details = remove.auditDetails().apply(7L, ActionResult.success(note));

        assertEquals("gives items to friends", details.oldValue());
        assertEquals(Map.of("about", "Helper", "author", "Mia"), details.metadata());
    }

    @Test
    void withoutAnObjectionTheNoteIsDeleted() {
        assertInstanceOf(ActionResult.Success.class, remove());

        verify(notes).deleteById(7L);
    }
}
