package dev.universaladmin.audit;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.Map;
import org.bukkit.Bukkit;
import org.bukkit.command.Command;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;

/**
 * Writes down the {@link StaffCommands} a member of the team types, if
 * {@code audit.staff-commands} is on. Only what players type: command blocks
 * would fill the log, and the console is in the server's own log.
 */
public final class StaffCommandListener implements Listener {

    /** The module the entries belong to in the filter - there is none of that name. */
    public static final String MODULE = "commands";

    private static final AuditEventType TYPE = AuditEventType.core("staff.command");

    private final AuditService audit;
    private final SettingsService settings;

    public StaffCommandListener(AuditService audit, SettingsService settings) {
        this.audit = audit;
        this.settings = settings;
    }

    /** Last, so that a command another plugin has cancelled or replaced is not recorded as it was typed. */
    @EventHandler(priority = EventPriority.MONITOR, ignoreCancelled = true)
    public void onCommand(PlayerCommandPreprocessEvent event) {
        Player player = event.getPlayer();
        if (!settings.get(CoreSettings.AUDIT_STAFF_COMMANDS) || !player.hasPermission(CorePermissions.MENU.value())) {
            return;
        }
        StaffCommands.match(event.getMessage()).filter(match -> mayUse(player, event.getMessage()))
                .ifPresent(match -> audit.record(entry(player, match)));
    }

    /** The server refuses it otherwise, and nothing happens that would have to be looked up. */
    private static boolean mayUse(Player player, String typed) {
        String label = typed.strip().substring(1).strip().split("\\s+", 2)[0];
        Command command = Bukkit.getCommandMap().getCommand(label);
        return command != null && command.testPermissionSilent(player);
    }

    private static AuditEvent entry(Player player, StaffCommands.Match match) {
        AuditEvent.Builder entry = AuditEvent.builder(TYPE,
                        Actor.player(player.getUniqueId(), PlayerNames.real(player), new PermissiblePermissionEvaluator(player)),
                        Source.COMMAND, "Used /" + match.text())
                .module(MODULE)
                .metadata(Map.of(ActionExecutor.AUDIT_ARG_PREFIX + 0, "/" + match.text(), ActionExecutor.AUDIT_ARG_PREFIX + 1, "/" + match.name()));
        if (match.player() != null) {
            Arguments.knownPlayer(match.player()).ifPresent(target -> entry.target(ActionTarget.player(target.id(), target.name())));
        }
        return entry.build();
    }
}
