package dev.universaladmin.modules.server;

import java.time.Instant;
import java.util.Arrays;
import java.util.Locale;
import java.util.Set;
import java.util.TreeSet;
import java.util.function.UnaryOperator;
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
     * The list after somebody edited it in a form. Only the names they added or took off are different: somebody else
     * may have changed the list while the form was open.
     *
     * @param shown   the list the form started with
     * @param typed   what became of it, with commas in between
     * @param account the account a name that is new on the list stands for, see
     *                {@link dev.universaladmin.modules.server.action.SetMaintenanceAllowedPlayersAction#account}
     */
    public Set<String> allowedAfterEdit(Set<String> shown, String typed, UnaryOperator<String> account) {
        Set<String> wanted = Arrays.stream(typed == null ? new String[0] : typed.split(","))
                .map(name -> name.trim().toLowerCase(Locale.ROOT)).filter(name -> !name.isEmpty()).collect(Collectors.toSet());
        Set<String> allowed = new TreeSet<>(allowedPlayers);
        allowed.removeIf(name -> shown.contains(name) && !wanted.contains(name));
        wanted.stream().filter(name -> !shown.contains(name)).map(account).map(name -> name.toLowerCase(Locale.ROOT)).forEach(allowed::add);
        return allowed;
    }
}
