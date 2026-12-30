package dev.universaladmin.notification;

import dev.universaladmin.gui.StatusToggleRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.UUID;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.title.Title;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * {@link NotificationService} that delivers notifications as in-game
 * chat/title/actionbar messages. A {@link Notification}'s message is an
 * already-resolved {@link dev.universaladmin.localization.MessageService}
 * string, so it is parsed as MiniMessage here - untrusted parts were already
 * escaped when the message was resolved.
 */
public final class InGameNotificationService implements NotificationService {

    /** Long enough to read an action bar message before the status line comes back. */
    private static final Duration ACTION_BAR_PAUSE = Duration.ofSeconds(3);

    private final StatusToggleRegistry statusLine;
    private final MessageService messages;
    private final StaffAlerts alerts;

    public InGameNotificationService(StatusToggleRegistry statusLine, MessageService messages, StaffAlerts alerts) {
        this.statusLine = statusLine;
        this.messages = messages;
        this.alerts = alerts;
    }

    @Override
    public void notifyPlayer(UUID playerId, Notification notification) {
        Player player = Bukkit.getPlayer(playerId);
        if (player != null) {
            player.sendMessage(render(notification, player));
        }
    }

    @Override
    public void notifyStaff(PermissionNode requiredPermission, Notification notification) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            if (player.hasPermission(requiredPermission.value())) {
                player.sendMessage(render(notification, player));
            }
        }
    }

    @Override
    public void notifyStaff(AlertKind kind, Notification notification) {
        alerts.receivers(kind).forEach(player -> player.sendMessage(render(notification, player)));
    }

    @Override
    public void broadcast(Component message) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.sendMessage(message);
        }
    }

    @Override
    public void broadcastTitle(Component title, Component subtitle, Duration fadeIn, Duration stay, Duration fadeOut) {
        Title adventureTitle = Title.title(title, subtitle, Title.Times.times(fadeIn, stay, fadeOut));
        for (Player player : Bukkit.getOnlinePlayers()) {
            player.showTitle(adventureTitle);
        }
    }

    @Override
    public void broadcastActionBar(Component message) {
        for (Player player : Bukkit.getOnlinePlayers()) {
            statusLine.pauseStatusLine(player.getUniqueId(), ACTION_BAR_PAUSE);
            player.sendActionBar(message);
        }
    }

    /** A {@link Notification#localized} or {@link Notification#personal} one built again for {@code player}, in their language. */
    private Component render(Notification notification, Player player) {
        Supplier<String> built = notification.personal() == null ? notification.localized() : () -> notification.personal().apply(player);
        return ComponentMessages.render(built == null ? notification.message() : LocaleScope.call(messages.localeOf(player), built));
    }
}
