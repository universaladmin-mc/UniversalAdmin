package dev.universaladmin.modules.server;

import java.time.Instant;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;

/**
 * Maintenance mode's persisted state - own domain model rather than a
 * {@link dev.universaladmin.settings.SettingDefinition}, since
 * {@link dev.universaladmin.settings.SettingsService} is read-only at
 * runtime (see {@link MaintenanceService}'s javadoc for why).
 *
 * @param reason         admin-facing only (shown on the dashboard/audit log), never sent to a blocked player
 * @param message        MiniMessage kick message override; blank/{@code null} falls back to
 *                        {@link dev.universaladmin.settings.CoreSettings#MAINTENANCE_KICK_MESSAGE}
 * @param allowedPlayers lower-cased player names allowed to join anyway, in addition to
 *                        {@link ServerPermissions#BYPASS_MAINTENANCE}
 */
public record MaintenanceState(
        boolean enabled, String reason, String message, Set<String> allowedPlayers, Instant updatedAt, String updatedBy) {

    public MaintenanceState {
        allowedPlayers = Set.copyOf(allowedPlayers);
    }

    public static MaintenanceState disabled() {
        return new MaintenanceState(false, null, null, Set.of(), Instant.EPOCH, null);
    }

    public boolean isAllowedByName(String playerName) {
        return allowedPlayers.contains(playerName.toLowerCase(Locale.ROOT));
    }

    /**
     * Whether whoever saw {@code shown} knows how it is: on or off, and if on, for which reason and with which message.
     * If not, somebody else switched it since, and a click now would take that back without saying so.
     */
    public boolean isStillAsIn(MaintenanceState shown) {
        return enabled == shown.enabled
                && (!enabled || Objects.equals(reason, shown.reason) && Objects.equals(message, shown.message));
    }

    /**
     * The list after somebody edited it. Only the names they added or took off are different: somebody else may have
     * changed the list since.
     *
     * @param shown  the list they started with
     * @param wanted what became of it
     */
    Set<String> allowedAfterEdit(Set<String> shown, Set<String> wanted) {
        Set<String> before = lowerCase(shown);
        Set<String> after = lowerCase(wanted);
        Set<String> allowed = new TreeSet<>(allowedPlayers);
        allowed.removeIf(name -> before.contains(name) && !after.contains(name));
        after.stream().filter(name -> !before.contains(name)).forEach(allowed::add);
        return allowed;
    }

    private static Set<String> lowerCase(Set<String> names) {
        return names.stream().map(name -> name.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
    }
}
