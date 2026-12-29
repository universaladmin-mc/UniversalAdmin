package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/** Which items lose the lines the game writes into a tooltip. That this works is asked of a real server in the menu scenarios. */
class GuiItemTest {

    private final List<ItemStack> cleaned = new ArrayList<>();
    private final MockedStatic<IconTooltip> tooltips = mockStatic(IconTooltip.class);

    GuiItemTest() {
        tooltips.when(() -> IconTooltip.clean(any())).thenAnswer(call -> {
            cleaned.add(call.getArgument(0));
            return call.getArgument(0);
        });
    }

    @AfterEach
    void close() {
        tooltips.close();
    }

    @Test
    void anIconHasOnlyOurText() {
        try (MockedConstruction<ItemStack> stacks = mockConstruction(ItemStack.class, (stack, context) -> when(stack.clone()).thenReturn(stack))) {
            GuiItem.of(Material.IRON_SWORD, Component.text("Punish"));
            GuiItem.of(Material.WRITTEN_BOOK, Component.text("History"), List.of(Component.text("Every punishment")));
            GuiItem.playerHead(mock(OfflinePlayer.class), Component.text("Mia"), List.of());

            assertEquals(3, stacks.constructed().size());
            assertEquals(stacks.constructed(), cleaned);
        }
    }

    @Test
    void aRealItemKeepsEverythingItSays() {
        ItemStack real = mock(ItemStack.class);
        ItemStack copy = mock(ItemStack.class);
        when(real.clone()).thenReturn(copy);

        assertSame(copy, new GuiItem(real).itemStack());
        assertEquals(List.of(), cleaned);
    }
}
