package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.PlayerMenuRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.CollisionState;
import dev.universaladmin.modules.moderation.GodmodeState;
import dev.universaladmin.modules.moderation.IpBanReach;
import dev.universaladmin.modules.moderation.PunishmentService;
import dev.universaladmin.modules.moderation.StaffModeState;
import dev.universaladmin.modules.moderation.VanishService;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNoteRepository;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplateService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.voice.VoiceChat;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The dependencies every Moderation GUI page needs, bundled into one
 * constructor parameter - same reasoning as {@code PlayerGuiContext} in the
 * Players module. Public (unlike the package-private {@code PlayerGuiContext})
 * because {@link dev.universaladmin.modules.moderation.ModerationModule}
 * builds exactly one instance and both passes it to this package's pages
 * and closes over it in the {@link ModeratePlayerMenuEntry}
 * it registers for the Players module to call into.
 *
 * @param punishmentNotes empty if the notes on punishments are off, because there is no table for them
 */
public record ModerationGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        PunishmentService punishmentService,
        ActionExecutor actionExecutor,
        SettingsService settings,
        VanishService vanishService,
        GodmodeState godmodeState,
        CollisionState collisionState,
        StaffModeState staffModeState,
        PunishmentTemplateService templates,
        ServiceRegistry services,
        PlayerMenuRegistry playerMenu,
        NetworkService network,
        IpBanReach ipBanReach,
        Optional<PunishmentNoteRepository> punishmentNotes) {

    /** The voice chat an extension connected, if any - only then can a mute be limited to the chat or the voice chat. */
    public Optional<VoiceChat> voiceChat() {
        return services.get(VoiceChat.class);
    }

    /** Whether {@code playerId} is on this server - "no" if {@code viewer} cannot see them, the menu must not give that away. */
    boolean onlineHere(Player viewer, UUID playerId) {
        Player player = Bukkit.getPlayer(playerId);
        return player != null && (player.equals(viewer) || viewer.canSee(player));
    }

    /** Whether {@code playerId} is on this server or on another one of the network, as far as {@code viewer} may know. */
    boolean online(Player viewer, UUID playerId) {
        return onlineHere(viewer, playerId) || network.enabled()
                && network.player(playerId).filter(player -> NetworkVisibility.canSee(viewer, network, player)).isPresent();
    }

    /** In the language of the menu being drawn. */
    Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
