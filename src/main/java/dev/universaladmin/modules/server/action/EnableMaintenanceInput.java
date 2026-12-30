package dev.universaladmin.modules.server.action;

import dev.universaladmin.modules.server.MaintenanceState;

/**
 * {@code reason} is admin-facing only (dashboard/audit). {@code message} overrides the default kick message if non-blank.
 *
 * @param shown the state as a form showed it, or {@code null}: with a command or a task nobody has looked at it
 */
public record EnableMaintenanceInput(String reason, String message, boolean kickNonBypassPlayers, MaintenanceState shown) {

    public EnableMaintenanceInput(String reason, String message, boolean kickNonBypassPlayers) {
        this(reason, message, kickNonBypassPlayers, null);
    }
}
