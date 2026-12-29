package dev.universaladmin.modules.moderation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.settings.SettingsService;
import io.papermc.paper.event.player.PrePlayerAttackEntityEvent;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.command.CommandMap;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.entity.EntityMountEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerArmorStandManipulateEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerDropItemEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.event.player.PlayerEvent;
import org.bukkit.event.player.PlayerInteractAtEntityEvent;
import org.bukkit.event.player.PlayerInteractEntityEvent;
import org.bukkit.event.player.PlayerPortalEvent;
import org.bukkit.event.player.PlayerSwapHandItemsEvent;
import org.bukkit.inventory.AnvilInventory;
import org.bukkit.inventory.ItemStack;
import org.bukkit.inventory.meta.ItemMeta;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Every way around a mute or a freeze that Bukkit reports as an event of its own. */
class MuteAndFreezeGuardTest {

    private final UUID id = UUID.randomUUID();
    private final Player player = mock(Player.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final PunishmentEnforcer enforcer = mock(PunishmentEnforcer.class);
    private final CommandMap commands = mock(CommandMap.class);
    private Optional<Punishment> mute = Optional.of(
            Punishment.issue(PunishmentType.MUTE, id, "Steve", null, null, "Admin", "Spam", null));
    private final MuteGuardListener muteGuard = new MuteGuardListener(asked -> asked.equals(id) ? mute : Optional.empty(), enforcer, settings);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        when(enforcer.muteNoticeFor(any(), any())).thenReturn(Component.text("You are muted"));
        when(settings.get(any())).thenReturn(true);
        doReturn(List.of("me", "msg", "tell")).when(settings).get(ModerationSettings.MUTE_BLOCKED_COMMANDS);
        doReturn(List.of()).when(settings).get(ModerationSettings.FREEZE_ALLOWED_COMMANDS);
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private boolean commandBlocked(String message) {
        PlayerCommandPreprocessEvent event = mock(PlayerCommandPreprocessEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getMessage()).thenReturn(message);
        muteGuard.onCommand(event);
        return Mockito.mockingDetails(event).getInvocations().stream()
                .anyMatch(call -> call.getMethod().getName().equals("setCancelled"));
    }

    @Test
    void aMutedPlayerCannotTalkThroughCommands() {
        Command essentialsMsg = mock(Command.class);
        when(essentialsMsg.getName()).thenReturn("msg");
        when(commands.getCommand("ewhisper")).thenReturn(essentialsMsg);

        assertTrue(commandBlocked("/me is still here"));
        assertTrue(commandBlocked("/MSG Alex hi"));
        assertTrue(commandBlocked("/minecraft:tell Alex hi"));
        assertTrue(commandBlocked("/ewhisper Alex hi"), "another plugin's alias of /msg");
        assertFalse(commandBlocked("/home"));
        assertFalse(commandBlocked("/report Alex insults me"));
        verify(player, Mockito.times(4)).sendMessage(Component.text("You are muted"));

        mute = Optional.empty();
        assertFalse(commandBlocked("/me is allowed again"));
    }

    @Test
    void aMutedPlayerCannotWriteOnSignsAndInBooks() {
        SignChangeEvent sign = mock(SignChangeEvent.class);
        when(sign.getPlayer()).thenReturn(player);
        when(sign.lines()).thenReturn(List.of(Component.empty(), Component.text("insult")));
        muteGuard.onSign(sign);
        verify(sign).setCancelled(true);

        SignChangeEvent blank = mock(SignChangeEvent.class);
        when(blank.getPlayer()).thenReturn(player);
        when(blank.lines()).thenReturn(List.of(Component.empty(), Component.text(" ")));
        muteGuard.onSign(blank);
        verify(blank, never()).setCancelled(true);

        PlayerEditBookEvent book = mock(PlayerEditBookEvent.class);
        when(book.getPlayer()).thenReturn(player);
        muteGuard.onBook(book);
        verify(book).setCancelled(true);

        when(settings.get(ModerationSettings.MUTE_BLOCK_WRITING)).thenReturn(false);
        PlayerEditBookEvent allowed = mock(PlayerEditBookEvent.class);
        when(allowed.getPlayer()).thenReturn(player);
        muteGuard.onBook(allowed);
        verify(allowed, never()).setCancelled(true);
    }

    @Test
    void aMutedPlayerCanRepairButNotRename() {
        ItemStack sword = item(null);
        ItemStack legend = item(Component.text("Legend"));

        verify(anvil(sword, item(Component.text("insult")))).setResult(null);
        verify(anvil(sword, item(null)), never()).setResult(any());
        verify(anvil(legend, item(Component.text("Legend"))), never()).setResult(any());
    }

    private PrepareAnvilEvent anvil(ItemStack first, ItemStack result) {
        PrepareAnvilEvent event = mock(PrepareAnvilEvent.class);
        AnvilInventory inventory = mock(AnvilInventory.class);
        when(inventory.getFirstItem()).thenReturn(first);
        when(event.getInventory()).thenReturn(inventory);
        when(event.getResult()).thenReturn(result);
        when(event.getViewers()).thenReturn(List.of(player));
        muteGuard.onAnvil(event);
        return event;
    }

    private static ItemStack item(Component name) {
        ItemStack item = mock(ItemStack.class);
        ItemMeta meta = mock(ItemMeta.class);
        when(item.hasItemMeta()).thenReturn(true);
        when(item.getItemMeta()).thenReturn(meta);
        when(meta.displayName()).thenReturn(name);
        return item;
    }

    @Test
    void aFrozenPlayerCannotGetAroundTheFreeze() {
        FreezeRuntimeState state = new FreezeRuntimeState();
        FreezeGuardListener guard = new FreezeGuardListener(state, settings);
        assertEquals(0, blocked(guard));

        state.setFrozen(id, true);
        assertEquals(8, blocked(guard));
    }

    @Test
    void aFrozenPlayerCanUseTheCommandsTheServerAllows() {
        FreezeRuntimeState state = new FreezeRuntimeState();
        state.setFrozen(id, true);
        FreezeGuardListener guard = new FreezeGuardListener(state, settings);
        assertEquals(1, typedWhileFrozen(guard, "/r I am here"));

        doReturn(List.of("/r", "msg")).when(settings).get(ModerationSettings.FREEZE_ALLOWED_COMMANDS);
        Command essentialsMsg = mock(Command.class);
        when(essentialsMsg.getName()).thenReturn("msg");
        when(commands.getCommand("t")).thenReturn(essentialsMsg);
        assertEquals(0, typedWhileFrozen(guard, "/r I am here"));
        assertEquals(0, typedWhileFrozen(guard, "/t Mia hello"));
        assertEquals(1, typedWhileFrozen(guard, "/rtp"));
        assertEquals(1, typedWhileFrozen(guard, "/spawn r"));
    }

    private int typedWhileFrozen(FreezeGuardListener guard, String message) {
        PlayerCommandPreprocessEvent event = mock(PlayerCommandPreprocessEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getMessage()).thenReturn(message);
        guard.onCommand(event);
        return cancelled(event);
    }

    /** How many of the events that have their own handler list are cancelled. */
    private int blocked(FreezeGuardListener guard) {
        EntityMountEvent mount = mock(EntityMountEvent.class);
        when(mount.getEntity()).thenReturn(player);
        guard.onMount(mount);
        return cancelled(mount)
                + fire(PlayerPortalEvent.class, guard::onPortal)
                + fire(PlayerInteractEntityEvent.class, guard::onInteractEntity)
                + fire(PlayerInteractAtEntityEvent.class, guard::onInteractAtEntity)
                + fire(PlayerArmorStandManipulateEvent.class, guard::onArmorStand)
                + fire(PrePlayerAttackEntityEvent.class, guard::onAttack)
                + fire(PlayerDropItemEvent.class, guard::onDrop)
                + fire(PlayerSwapHandItemsEvent.class, guard::onSwapHands);
    }

    private <E extends PlayerEvent & Cancellable> int fire(Class<E> type, Consumer<E> handler) {
        E event = mock(type);
        when(event.getPlayer()).thenReturn(player);
        handler.accept(event);
        return cancelled(event);
    }

    private static int cancelled(Object event) {
        return (int) Mockito.mockingDetails(event).getInvocations().stream()
                .filter(call -> call.getMethod().getName().equals("setCancelled")).count();
    }
}
