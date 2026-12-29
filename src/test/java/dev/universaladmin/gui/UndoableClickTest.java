package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** After a change that took one click, the chat says what it was before and offers the way back. */
class UndoableClickTest {

    private static final ActionId ID = ActionId.core("test.change");

    private final Player viewer = mock(Player.class);
    private final ActionExecutor actions = mock(ActionExecutor.class);
    private final UndoableClick click = new UndoableClick(actions, new ImmediateScheduler(), RealMessages.load("de_DE"));
    private final AtomicInteger drawnAgain = new AtomicInteger();

    @BeforeEach
    void setUp() {
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.getName()).thenReturn("Nora");
        when(viewer.locale()).thenReturn(Locale.GERMANY);
        when(viewer.isOnline()).thenReturn(true);
    }

    @Test
    void aChangeNamesTheOldValueAndOffersTheWayBack() {
        answers(ActionResult.success("alt", MessageKey.of("worlds.result.gamerule-set"),
                "world", "Inventar behalten", MessageKey.of("gui.off"), MessageKey.of("gui.on")));

        String said = run("alt");

        assertTrue(said.contains("Inventar behalten in world ist jetzt aus (vorher an)"), said);
        assertTrue(said.contains("Rückgängig"), said);
        assertEquals(1, drawnAgain.get());
    }

    @Test
    void whatDidNotChangeHasNothingToUndo() {
        answers(ActionResult.success("neu", MessageKey.of("worlds.result.gamerule-set"), "world", "x", "1", "1"));

        assertFalse(run(null).contains("Rückgängig"));
    }

    @Test
    void whatFailedHasNothingToUndo() {
        answers(ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, MessageKey.of("worlds.action.world-not-found")));

        assertFalse(run("alt").contains("Rückgängig"));
        assertEquals(1, drawnAgain.get());
    }

    @Test
    void theWayBackIsTheSameActionWithTheOldValue() {
        answers(ActionResult.success("neu", MessageKey.of("command.done")));

        click.undo(viewer, ID, "alt", Optional::empty);

        verify(actions).execute(eq(ID), any(), eq("alt"));
    }

    /** The chat only shows that there is a button; which action is behind it is asked here. */
    @Test
    void theWayBackCanBeAnotherAction() {
        answers(ActionResult.success("neu", MessageKey.of("command.done")));
        ActionId off = ActionId.core("test.off");

        click.<String, Integer, String>run(viewer, ID, "neu", off, result -> 7, drawnAgain::incrementAndGet);
        verify(actions).execute(eq(ID), any(), eq("neu"));
        click.undo(viewer, off, 7, Optional::empty);

        verify(actions).execute(eq(off), any(), eq(7));
        assertEquals(1, drawnAgain.get());
    }

    /** Two in one menu: taking back one's own change overwrote what the other one had chosen since. */
    @Test
    void whatSomebodyElseChangedSinceStays() {
        click.undo(viewer, ID, "alt", () -> Optional.of(new UndoableClick.Other("Inventar behalten", MessageKey.of("gui.on"))));

        verify(actions, never()).execute(any(), any(), any());
        assertTrue(said().contains("Inventar behalten ist jetzt an"), said());
    }

    private void answers(ActionResult<String> result) {
        when(actions.<String, String>execute(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(result));
    }

    private String run(String previous) {
        click.<String, String>run(viewer, ID, "neu", result -> previous, change -> Optional.empty(), drawnAgain::incrementAndGet);
        return said();
    }

    private String said() {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(viewer).sendMessage(sent.capture());
        return PlainTextComponentSerializer.plainText().serialize(sent.getValue());
    }
}
