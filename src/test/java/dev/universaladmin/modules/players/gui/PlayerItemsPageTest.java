package dev.universaladmin.modules.players.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.inventory.LiveInventoryKind;
import dev.universaladmin.modules.players.inventory.LiveInventoryService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

/** The live editors change items without an action, so they ask the guards themselves. */
class PlayerItemsPageTest {

    private final UUID owner = UUID.randomUUID();
    private final Player viewer = mock(Player.class);
    private final Player target = mock(Player.class);
    private final GuiView view = mock(GuiView.class, RETURNS_DEEP_STUBS);
    private final LiveInventoryService live = mock(LiveInventoryService.class);
    private final ActionExecutor executor =
            new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
    private final List<Object> asked = new ArrayList<>();
    private final PlayerGuiContext context;

    PlayerItemsPageTest() {
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.getName()).thenReturn("Helper");
        when(viewer.hasPermission(anyString())).thenReturn(true);
        when(viewer.canSee(target)).thenReturn(true);
        MessageService messages = mock(MessageService.class, call -> call.getMethod().getReturnType() == String.class
                ? call.getArguments()[0].toString() : null);
        context = new PlayerGuiContext(mock(GuiFramework.class, RETURNS_DEEP_STUBS), messages, null, null, executor, null, null, live, null, null);
    }

    private void protectOwner() {
        executor.addGuard((who, action, player) -> {
            asked.add(action);
            return owner.equals(player.playerId())
                    ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.too-high")))
                    : Optional.empty();
        });
    }

    private void render() {
        GuiRenderContext render = new GuiRenderContext(view, null, viewer);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS);
                MockedStatic<GuiItem> items = mockStatic(GuiItem.class, RETURNS_DEEP_STUBS)) {
            bukkit.when(() -> Bukkit.getPlayer(owner)).thenReturn(target);
            new PlayerInventoryPage(context, owner, "Owner").renderContent(render);
            new PlayerEnderChestPage(context, owner, "Owner").renderContent(render);
        }
    }

    private void verifyStarted(boolean editable) {
        verify(view, times(2)).editable(editable);
        verify(live).start(any(), any(), any(), eq(LiveInventoryKind.INVENTORY), eq(editable), anyList());
        verify(live).start(any(), any(), any(), eq(LiveInventoryKind.ENDER_CHEST), eq(editable), anyList());
    }

    @Test
    void withoutAnObjectionTheyAreEditors() {
        render();

        verifyStarted(true);
    }

    @Test
    void anObjectionLeavesThemViewOnly() {
        protectOwner();

        render();

        verifyStarted(false);
        assertEquals(List.of(PlayerActionIds.INVENTORY_EDIT, PlayerActionIds.ENDERCHEST_EDIT), asked);
    }

    /** Whoever may only look is not refused anything. */
    @Test
    void withoutThePermissionNobodyIsAsked() {
        when(viewer.hasPermission(anyString())).thenReturn(false);
        protectOwner();

        render();

        verifyStarted(false);
        assertEquals(List.of(), asked);
    }
}
