package dev.universaladmin.modules.moderation;

import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.HumanEntity;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.block.SignChangeEvent;
import org.bukkit.event.inventory.PrepareAnvilEvent;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerEditBookEvent;
import org.bukkit.inventory.ItemStack;

/**
 * The ways around the chat for a player whose mute covers the chat: commands
 * others read ({@code /me}, {@code /msg}, ... - {@code
 * moderation.mute.blocked-commands}) and text left in the world on signs, in
 * books and on renamed items ({@code moderation.mute.block-writing}). The
 * chat itself is {@link ModerationChatListener}'s.
 *
 * <p>These events run on the main thread, so the mute comes from memory
 * ({@link ModerationPlayerStatus}) and not from the database.
 */
final class MuteGuardListener implements Listener {

    private final Function<UUID, Optional<Punishment>> chatMute;
    private final PunishmentEnforcer enforcer;
    private final SettingsService settings;

    /** @param chatMute the mute that silences a player in the chat right now, from memory */
    MuteGuardListener(Function<UUID, Optional<Punishment>> chatMute, PunishmentEnforcer enforcer, SettingsService settings) {
        this.chatMute = chatMute;
        this.enforcer = enforcer;
        this.settings = settings;
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        chatMute.apply(event.getPlayer().getUniqueId()).filter(mute -> blocksCommand(settings, event.getMessage())).ifPresent(mute -> {
            event.setCancelled(true);
            event.getPlayer().sendMessage(enforcer.muteNoticeFor(event.getPlayer(), mute));
        });
    }

    /** As typed or by its real name - {@code /minecraft:tell} and another plugin's alias of {@code /msg} count, too. */
    static boolean blocksCommand(SettingsService settings, String message) {
        List<String> blocked = settings.get(ModerationSettings.MUTE_BLOCKED_COMMANDS);
        if (blocked.isEmpty()) {
            return false;
        }
        String typed = message.substring(message.startsWith("/") ? 1 : 0).trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        String label = typed.substring(typed.indexOf(':') + 1);
        Command command = Bukkit.getCommandMap().getCommand(typed);
        return blocked.stream().map(entry -> entry.startsWith("/") ? entry.substring(1) : entry)
                .anyMatch(entry -> entry.equalsIgnoreCase(label) || (command != null && entry.equalsIgnoreCase(command.getName())));
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onSign(SignChangeEvent event) {
        if (event.lines().stream().allMatch(line -> PlainTextComponentSerializer.plainText().serialize(line).isBlank())) {
            return;
        }
        writingMute(event.getPlayer()).ifPresent(mute -> {
            event.setCancelled(true);
            event.getPlayer().sendMessage(enforcer.muteNoticeFor(event.getPlayer(), mute));
        });
    }

    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onBook(PlayerEditBookEvent event) {
        writingMute(event.getPlayer()).ifPresent(mute -> {
            event.setCancelled(true);
            event.getPlayer().sendMessage(enforcer.muteNoticeFor(event.getPlayer(), mute));
        });
    }

    /** Repairing and combining stay possible - only a new name is refused. */
    @EventHandler(priority = EventPriority.HIGH)
    public void onAnvil(PrepareAnvilEvent event) {
        Component name = nameOf(event.getResult());
        if (name == null || name.equals(nameOf(event.getInventory().getFirstItem()))) {
            return;
        }
        for (HumanEntity viewer : event.getViewers()) {
            if (viewer instanceof Player player) {
                writingMute(player).ifPresent(mute -> {
                    event.setResult(null);
                    // Fired for every letter typed - the chat would fill up.
                    player.sendActionBar(enforcer.muteNoticeFor(player, mute));
                });
            }
        }
    }

    private static Component nameOf(ItemStack item) {
        return item == null || !item.hasItemMeta() ? null : item.getItemMeta().displayName();
    }

    private Optional<Punishment> writingMute(Player player) {
        return blocksWriting(settings) ? chatMute.apply(player.getUniqueId()) : Optional.empty();
    }

    static boolean blocksWriting(SettingsService settings) {
        return settings.get(ModerationSettings.MUTE_BLOCK_WRITING);
    }
}
