package dev.universaladmin.modules.moderation;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.NoAnswerException;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.util.Optional;
import java.util.logging.Logger;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;

/**
 * Cancels chat for a player with a mute that covers the chat (a chat-only
 * or full mute - voice-only mutes are the voice chat extension's, ADR 0022) - pure event-to-service-call
 * translation (see {@link ModerationJoinListener}'s javadoc for the same
 * rule). Uses the modern Paper {@link AsyncChatEvent}, not the deprecated
 * Bukkit {@code AsyncPlayerChatEvent}.
 *
 * <p>The answer comes from memory ({@link ModerationPlayerStatus}), so a slow
 * database never holds up the chat. Only for a player whose mutes are not
 * loaded - let in while the database was silent, or online while the plugin
 * starts - the database is asked, with the wait and the rule of the login
 * ({@link LoginGuard}).
 */
public final class ModerationChatListener implements Listener {

    private final PunishmentService punishmentService;
    private final ModerationPlayerStatus status;
    private final PunishmentEnforcer enforcer;
    private final LoginGuard guard;
    private final MessageService messages;
    private final Logger logger;

    public ModerationChatListener(PunishmentService punishmentService, ModerationPlayerStatus status, PunishmentEnforcer enforcer,
            LoginGuard guard, MessageService messages, Logger logger) {
        this.punishmentService = punishmentService;
        this.status = status;
        this.enforcer = enforcer;
        this.guard = guard;
        this.messages = messages;
        this.logger = logger;
    }

    // ignoreCancelled: a message the Chat module already routed to staff
    // chat (or blocked for chat lock/slow mode) must not additionally
    // trigger a "you are muted" reply.
    @EventHandler(priority = EventPriority.HIGH, ignoreCancelled = true)
    public void onChat(AsyncChatEvent event) {
        Player player = event.getPlayer();
        Optional<Punishment> mute;
        try {
            mute = status.loaded(player.getUniqueId()) ? status.chatMutePunishment(player.getUniqueId()) : ask(event);
        } catch (NoAnswerException e) {
            if (guard.refusesUnchecked()) {
                event.setCancelled(true);
                player.sendMessage(ComponentMessages.render(
                        messages.get(player, MessageKey.of("moderation.enforcement.chat-unchecked"))));
                logger.warning(() -> "Held back a chat message of " + PlayerNames.real(player)
                        + ": the database could not be asked about mutes (" + e.getMessage()
                        + "). See database.when-login-check-fails in config.yml.");
            }
            return;
        }
        mute.ifPresent(punishment -> {
            event.setCancelled(true);
            player.sendMessage(enforcer.muteNoticeFor(player, punishment));
        });
    }

    private Optional<Punishment> ask(AsyncChatEvent event) throws NoAnswerException {
        if (!event.isAsynchronous()) {
            // A plugin made the player say something: this is the main thread, which waits for nothing.
            throw new NoAnswerException("not loaded yet");
        }
        return guard.await(punishmentService.activeChatMute(event.getPlayer().getUniqueId()));
    }
}
