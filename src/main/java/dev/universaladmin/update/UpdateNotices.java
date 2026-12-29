package dev.universaladmin.update;

import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * What staff are told about updates: one message with every plugin that has
 * one, and a button that leads to the list for whoever may install them.
 * Main thread.
 */
public final class UpdateNotices {

    private final UpdateState state;
    private final StaffAlerts alerts;
    private final AlertKind alert;
    private final MessageService messages;
    private final SettingsService settings;

    public UpdateNotices(UpdateState state, StaffAlerts alerts, AlertKind alert, MessageService messages, SettingsService settings) {
        this.settings = settings;
        this.state = state;
        this.alerts = alerts;
        this.alert = alert;
        this.messages = messages;
    }

    /** Everybody online who wants to know. */
    void tellStaff() {
        alerts.receivers(alert).forEach(this::tell);
    }

    boolean wants(Player player) {
        return alerts.wants(player, alert);
    }

    /** Nothing if everything is up to date. */
    void tell(Player player) {
        LocaleScope.call(messages.localeOf(player), () -> notice(player.hasPermission(CorePermissions.UPDATE_APPLY.value())))
                .ifPresent(player::sendMessage);
    }

    private Optional<Component> notice(boolean mayInstall) {
        // Switched off, only /admin update looks for new versions, and only whoever typed it is told.
        String available = settings.get(CoreSettings.UPDATE_CHECK_ENABLED) ? names(state.notDownloaded()) : "";
        String waiting = names(state.waitingForRestart());
        String withdrawn = names(UpdateState.versions(state.withdrawn()));
        StringBuilder text = new StringBuilder();
        if (!available.isEmpty()) {
            text.append(messages.get(MessageKey.of("update.notice.available"), available));
        }
        if (!waiting.isEmpty()) {
            text.append(text.isEmpty() ? "" : "<newline>").append(messages.get(MessageKey.of("update.notice.waiting"), waiting));
        }
        if (!withdrawn.isEmpty()) {
            text.append("<newline>").append(messages.get(MessageKey.of("update.notice.withdrawn"), withdrawn));
        }
        if (text.isEmpty()) {
            return Optional.empty();
        }
        if (mayInstall) {
            text.append(messages.get(MessageKey.of("update.notice.open")));
        }
        return Optional.of(ComponentMessages.render(text.toString()));
    }

    /** {@code UniversalAdmin 2.6.0, UniversalAdminTAB 2.1.0}. */
    static String names(Map<String, String> versions) {
        return new TreeMap<>(versions).entrySet().stream().map(plugin -> plugin.getKey() + " " + plugin.getValue())
                .collect(Collectors.joining(", "));
    }
}
