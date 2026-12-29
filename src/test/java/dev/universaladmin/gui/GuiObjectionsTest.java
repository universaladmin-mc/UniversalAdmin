package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.CALLS_REAL_METHODS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.PermissionNode;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** A button whose click would be refused is grey and says why, instead of failing after the click. */
class GuiObjectionsTest {

    private static final ActionId BAN = ActionId.core("moderation.ban");
    private static final ActionId UNBAN = ActionId.core("moderation.unban");

    private final ActionTarget owner = ActionTarget.player(UUID.randomUUID(), "Olivia");
    private final ActionTarget steve = ActionTarget.player(UUID.randomUUID(), "Steve");
    private final Player viewer = mock(Player.class);
    private final Inventory inventory = mock(Inventory.class);
    private final GuiItem item = mock(GuiItem.class);
    private final GuiItem grey = mock(GuiItem.class);
    private final ItemStack coloured = mock(ItemStack.class);
    private final ItemStack greyed = mock(ItemStack.class);
    private GuiView view;

    @BeforeEach
    void setUp() {
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.getName()).thenReturn("Helper");
        when(viewer.hasPermission(anyString())).thenReturn(true);
        when(item.itemStack()).thenReturn(coloured);
        when(grey.itemStack()).thenReturn(greyed);
        when(item.unavailable(any())).thenReturn(grey);

        ActionExecutor executor = new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
        executor.addGuard(new ActionGuard() {
            @Override
            public Optional<ValidationError> check(ActionContext context, ActionId action, ActionTarget target) {
                return refuse("higher", target);
            }

            @Override
            public Optional<ValidationError> checkUndo(ActionContext context, ActionId action, ActionTarget issuer) {
                return refuse("undo", issuer);
            }
        });
        MessageService messages = mock(MessageService.class, call -> call.getMethod().getReturnType() == String.class
                ? call.getArguments()[0].toString() : null);
        GuiWindow window = mock(GuiWindow.class);
        when(window.getInventory()).thenReturn(inventory);
        view = new GuiView(mock(GuiPage.class), window, GuiObjections.of(executor, messages));
        when(window.current()).thenReturn(view);
    }

    private Optional<ValidationError> refuse(String key, ActionTarget player) {
        return player.equals(owner)
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of(key), player.displayName()))
                : Optional.empty();
    }

    private void assertGrey(GuiButton button) {
        view.place(9, button, viewer);
        verify(inventory).setItem(9, greyed);
        assertTrue(view.buttonAt(9).isEmpty(), "nothing to click");
    }

    @Test
    void whatWouldBeRefusedIsGrey() {
        assertGrey(GuiButton.of(item, click -> { }).against(BAN, owner));
    }

    @Test
    void whatWouldBeRefusedBecauseOfTheIssuerIsGrey() {
        assertGrey(GuiButton.of(item, click -> { }).against(UNBAN, steve).undoing(UNBAN, owner));
    }

    @Test
    void everythingElseStaysAsItWas() {
        GuiButton button = GuiButton.of(item, click -> { }).against(BAN, steve).undoing(UNBAN, steve);
        view.place(9, button, viewer);

        verify(inventory).setItem(9, coloured);
        assertEquals(Optional.of(button), view.buttonAt(9));
    }

    /** What somebody may not do at all stays hidden, whoever it is about. */
    @Test
    void thePermissionComesFirst() {
        when(viewer.hasPermission("universaladmin.moderation.ban")).thenReturn(false);
        view.place(9, new GuiButton(item, PermissionNode.core("moderation.ban"), click -> { }).against(BAN, owner), viewer);

        verify(inventory, never()).setItem(anyInt(), any());
    }

    @Test
    void anEntryOnTheProfileSaysWhichActionItLeadsTo() {
        PlayerMenuEntry entry = mock(PlayerMenuEntry.class, CALLS_REAL_METHODS);
        when(entry.icon(any(), any())).thenReturn(item);
        when(entry.permission()).thenReturn(null);
        assertFalse(entry.button(viewer, new PlayerRef(owner.playerId(), "Olivia")).objection(refusing(), viewer).isPresent());

        when(entry.action(any())).thenReturn(Optional.of(BAN));
        assertEquals("core:moderation.ban", PlainTextComponentSerializer.plainText().serialize(
                entry.button(viewer, new PlayerRef(owner.playerId(), "Olivia")).objection(refusing(), viewer).orElseThrow()));
    }

    /** Refuses everything, with the name of the action as the reason. */
    private static GuiObjections refusing() {
        return new GuiObjections() {
            @Override
            public Optional<Component> against(Player viewer, ActionId action, ActionTarget player) {
                return Optional.of(Component.text(action.toString()));
            }

            @Override
            public Optional<Component> undoing(Player viewer, ActionId action, ActionTarget issuer) {
                return Optional.empty();
            }
        };
    }
}
