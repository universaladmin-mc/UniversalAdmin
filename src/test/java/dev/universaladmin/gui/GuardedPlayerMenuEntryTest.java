package dev.universaladmin.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedConstruction;
import org.mockito.MockedStatic;

/** An extension whose button throws costs that button, not the profile. */
class GuardedPlayerMenuEntryTest {

    private static final PlayerRef TARGET = new PlayerRef(UUID.randomUUID(), "Mia");

    private final Player viewer = mock(Player.class);
    private final List<String> logged = new ArrayList<>();
    private final MockedConstruction<ItemStack> stacks =
            mockConstruction(ItemStack.class, (stack, context) -> when(stack.clone()).thenReturn(stack));
    private final MockedStatic<IconTooltip> tooltips = mockStatic(IconTooltip.class, call -> call.getArgument(0));
    private final Working entry = new Working();
    private final PlayerMenuEntry guarded = new GuardedPlayerMenuEntry(entry, RealMessages.load("en_US"), logger());

    @AfterEach
    void close() {
        tooltips.close();
        stacks.close();
    }

    /** Works, except for what {@link #broken} names. */
    private static final class Working implements PlayerMenuEntry {

        private final GuiItem icon = GuiItem.of(Material.EMERALD, Component.text("Balance"));
        private String broken = "";
        private int clicks;

        private void maybeThrow(String part) {
            if (broken.equals(part)) {
                throw new NoClassDefFoundError("shop/Shop");
            }
        }

        @Override
        public String id() {
            return "shop:balance";
        }

        @Override
        public PermissionNode permission() {
            maybeThrow("permission");
            return null;
        }

        @Override
        public boolean visible(Player viewer, PlayerRef target) {
            maybeThrow("visible");
            return true;
        }

        @Override
        public GuiItem icon(Player viewer, PlayerRef target) {
            maybeThrow("icon");
            return icon;
        }

        @Override
        public CompletableFuture<Supplier<GuiItem>> detailedIcon(Player viewer, PlayerRef target) {
            maybeThrow("lookup");
            return CompletableFuture.completedFuture(() -> {
                maybeThrow("detailed icon");
                return icon;
            });
        }

        @Override
        public void onClick(GuiClickContext context, PlayerRef target) {
            maybeThrow("click");
            clicks++;
        }
    }

    private Logger logger() {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                logged.add(record.getMessage());
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
        return logger;
    }

    private GuiClickContext click() {
        GuiClickContext context = mock(GuiClickContext.class);
        when(context.viewer()).thenReturn(viewer);
        return context;
    }

    @Test
    void anEntryThatWorksIsWhatItWas() {
        assertTrue(guarded.visible(viewer, TARGET));
        assertSame(entry.icon.itemStack(), guarded.button(viewer, TARGET).item().itemStack());
        guarded.button(viewer, TARGET).handle(click());
        assertEquals(1, entry.clicks);
        assertSame(entry.icon, guarded.detailedIcon(viewer, TARGET).join().get());
        assertEquals(List.of(), logged);
    }

    @Test
    void oneThatCannotSayWhetherItIsVisibleIsLeftOut() {
        for (String part : List.of("visible", "permission")) {
            entry.broken = part;
            assertFalse(guarded.visible(viewer, TARGET), part);
        }
    }

    @Test
    void oneWithoutAnIconIsGreyAndDoesNothing() {
        entry.broken = "icon";

        GuiButton button = guarded.button(viewer, TARGET);

        assertTrue(button.isVisibleTo(viewer));
        button.handle(click());
        assertEquals(0, entry.clicks);
        assertEquals(1, logged.size());
    }

    @Test
    void whoeverClicksOneThatFailsIsTold() {
        entry.broken = "click";
        GuiButton button = guarded.button(viewer, TARGET);

        button.handle(click());
        button.handle(click());

        verify(viewer, times(2)).sendMessage(any(Component.class));
        assertEquals(1, logged.size());
    }

    @Test
    void aNumberThatCannotBeLookedUpLeavesTheButtonAsItIs() {
        entry.broken = "lookup";
        assertEquals(null, guarded.detailedIcon(viewer, TARGET));

        entry.broken = "detailed icon";
        assertSame(entry.icon.itemStack(), guarded.detailedIcon(viewer, TARGET).join().get().itemStack());
    }

    @Test
    void aCauseIsInTheLogOnceNotWithEveryRefresh() {
        entry.broken = "visible";
        for (int refresh = 0; refresh < 5; refresh++) {
            guarded.visible(viewer, TARGET);
        }

        assertEquals(1, logged.size());
        assertTrue(logged.getFirst().contains("shop:balance"), logged.getFirst());
    }
}
