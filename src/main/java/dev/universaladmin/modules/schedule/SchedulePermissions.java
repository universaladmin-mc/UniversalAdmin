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
    /** Tasks that run on another server of a network, or on all of them: rights here say nothing about the others. */
    public static final PermissionNode NETWORK = PermissionNode.core("schedule.network");

    private SchedulePermissions() {
    }

    static List<PermissionDefinition> all() {
        return List.of(
                new PermissionDefinition(VIEW, "See the scheduled tasks", PermissionDefault.OP),
                new PermissionDefinition(MANAGE, "Create, change, run, skip and delete scheduled tasks", PermissionDefault.OP),
                new PermissionDefinition(COMMANDS, "Schedule console commands (also needs schedule.console-commands in config.yml)",
                        PermissionDefault.OP),
                // Not for operators: in a network each server has its own, and one of a build server must not stop the others.
                new PermissionDefinition(NETWORK, "In a network: schedule tasks for other servers, or for all of them", PermissionDefault.FALSE));
    }
}
