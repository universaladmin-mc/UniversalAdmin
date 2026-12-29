package dev.universaladmin.modules.schedule;

import dev.universaladmin.permission.PermissionDefault;
import dev.universaladmin.permission.PermissionDefinition;
import dev.universaladmin.permission.PermissionNode;
import java.util.List;

/**
 * Permission nodes of the Schedule module. Creating, changing or starting a
 * task also takes the node of what it does ({@link TaskRules}): nobody gets
 * around {@code universaladmin.server.restart} by planning a restart.
 */
public final class SchedulePermissions {

    /** See the tasks. */
    public static final PermissionNode VIEW = PermissionNode.core("schedule.view");
    /** Create, change, run, skip, postpone and delete tasks. */
    public static final PermissionNode MANAGE = PermissionNode.core("schedule.manage");
    /** Tasks that run console commands - as powerful as the console. */
    public static final PermissionNode COMMANDS = PermissionNode.core("schedule.commands");

    private SchedulePermissions() {
    }

    static List<PermissionDefinition> all() {
        return List.of(
                new PermissionDefinition(VIEW, "See the scheduled tasks", PermissionDefault.OP),
                new PermissionDefinition(MANAGE, "Create, change, run, skip and delete scheduled tasks", PermissionDefault.OP),
                new PermissionDefinition(COMMANDS, "Schedule console commands (also needs schedule.console-commands in config.yml)",
                        PermissionDefault.OP));
    }
}
