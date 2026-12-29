package dev.universaladmin.modules.players.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.bukkit.inventory.Inventory;
import org.junit.jupiter.api.Test;

/** What the other modules get to use of this one, e.g. for the Staff Mode tools. */
class PlayersGuiTest {

    private final Player viewer = mock(Player.class);
    private final PlayerRef target = new PlayerRef(UUID.randomUUID(), "Alex");
    private final ActionExecutor executor = mock(ActionExecutor.class);
    private final MessageService messages = mock(MessageService.class);
    private final PlayerTools tools = new PlayersGui(new PlayerGuiContext(
            mock(GuiFramework.class, RETURNS_DEEP_STUBS), messages, null, null, executor, null, null, null, null, null));

    PlayersGuiTest() {
        when(viewer.getUniqueId()).thenReturn(UUID.randomUUID());
        when(viewer.getName()).thenReturn("Helper");
        when(messages.get(eq(viewer), any(MessageKey.class))).thenAnswer(call -> call.getArgument(1).toString());
    }

    /** A tool is a shortcut, not a permission. */
    @Test
    void withoutThePermissionNothingOpensAndTheViewerIsTold() {
        when(viewer.hasPermission(anyString())).thenReturn(false);

        tools.openProfile(viewer, target);
        tools.openInventory(viewer, target);
        tools.openEnderChest(viewer, target);

        verify(viewer, times(3)).sendMessage(any(Component.class));
        verify(viewer, never()).openInventory(any(Inventory.class));
    }

    @Test
    void goingThereAndBringingAreTheTeleportAction() {
        List<Object> inputs = new ArrayList<>();
        when(executor.execute(eq(PlayerActionIds.TELEPORT), any(), any())).thenAnswer(call -> {
            inputs.add(call.getArgument(2));
            return new CompletableFuture<>();
        });

        tools.goTo(viewer, target);
        tools.bring(viewer, target);

        assertEquals(List.of(TeleportInput.of(TeleportKind.ADMIN_TO_PLAYER, target.id()),
                TeleportInput.of(TeleportKind.BRING_TO_ADMIN, target.id())), inputs);
    }
}
