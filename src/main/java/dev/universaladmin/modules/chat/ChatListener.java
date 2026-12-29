package dev.universaladmin.modules.chat;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import dev.universaladmin.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Locale;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.Cancellable;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * Translates chat events into {@link ChatService} decisions: staff chat
 * (toggled, or a message starting with {@code chat.staff-chat.prefix}) is
 * routed to {@link ChatActions#STAFF_MESSAGE}; chat lock and slow mode
 * cancel a public message ({@code /me} included) with a short explanation. Runs early (LOW) so
 * staff chat never reaches public chat, and before the Moderation module's
 * mute check, which skips messages already cancelled here.
 */
public final class ChatListener implements Listener {

    private final ChatService chat;
    private final ActionExecutor actions;
    private final SettingsService settings;
    private final MessageService messages;

    public ChatListener(ChatService chat, ActionExecutor actions, SettingsService settings, MessageService messages) {
        this.chat = chat;
        this.actions = actions;
        this.settings = settings;
        this.messages = messages;
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        String plain = PlainTextComponentSerializer.plainText().serialize(event.message());

        if (player.hasPermission(ChatPermissions.STAFF_CHAT.value())) {
            String prefix = settings.get(ChatSettings.STAFF_CHAT_PREFIX);
            boolean prefixed = !prefix.isEmpty() && plain.startsWith(prefix) && plain.length() > prefix.length();
            if (prefixed || chat.staffChatToggled(player.getUniqueId())) {
                event.setCancelled(true);
                String message = prefixed ? plain.substring(prefix.length()) : plain;
                if (!message.isBlank()) {
                    actions.execute(ChatActions.STAFF_MESSAGE, contextFor(player), message);
                }
                return;
            }
        }

        applyRules(player, event);
    }

    /** {@code /me} says something to everyone, too - chat lock and slow mode apply to it as to a message. */
    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        if ((chat.locked() || !chat.slowMode().isZero()) && isEmote(event.getMessage())) {
            applyRules(event.getPlayer(), event);
        }
    }

    /** As typed ({@code /minecraft:me} included), or another plugin's alias of a command named {@code me}. */
    private static boolean isEmote(String message) {
        String typed = message.substring(1).trim().split("\\s+", 2)[0].toLowerCase(Locale.ROOT);
        if (typed.substring(typed.indexOf(':') + 1).equals("me")) {
            return true;
        }
        Command command = Bukkit.getCommandMap().getCommand(typed);
        return command != null && command.getName().equalsIgnoreCase("me");
    }

    private void applyRules(Player player, Cancellable event) {
        switch (chat.check(player.getUniqueId(), player.hasPermission(ChatPermissions.BYPASS.value()))) {
            case ChatService.Decision.Allowed allowed -> {
            }
            case ChatService.Decision.Locked locked -> {
                event.setCancelled(true);
                player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("chat.locked-blocked"))));
            }
            case ChatService.Decision.SlowMode slow -> {
                event.setCancelled(true);
                player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("chat.slowmode-blocked"),
                        DurationParser.format(slow.retryAfter().plusSeconds(1)))));
            }
        }
    }

    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        chat.forget(event.getPlayer().getUniqueId());
    }

    private static ActionContext contextFor(Player player) {
        return new ActionContext(Actor.player(player.getUniqueId(), PlayerNames.real(player), new PermissiblePermissionEvaluator(player)),
                Source.COMMAND);
    }
}
