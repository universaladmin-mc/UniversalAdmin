package dev.universaladmin.update;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.Actor;
import dev.universaladmin.command.CommandRegistry;

/**
 * Which ways to restart the server somebody has: the Server and the Schedule
 * module may be switched off, and not everybody who installs updates may stop
 * the server.
 */
public final class RestartOptions {

    /** {@code /admin server restart}. */
    private static final ActionId RESTART = ActionId.core("server.restart");
    /** What {@code /admin schedule} is opened for. */
    private static final ActionId PLAN = ActionId.core("schedule.create");

    private final ActionRegistry actions;
    private final CommandRegistry commands;

    public RestartOptions(ActionRegistry actions, CommandRegistry commands) {
        this.actions = actions;
        this.commands = commands;
    }

    boolean mayRestart(Actor actor) {
        return may(actor, "server", RESTART);
    }

    /** Whoever may plan tasks still needs the right to restart for one that does. */
    boolean mayPlan(Actor actor) {
        return may(actor, "schedule", PLAN) && actions.get(RESTART).map(restart -> actor.hasPermission(restart.permission())).orElse(false);
    }

    private boolean may(Actor actor, String command, ActionId action) {
        return commands.find(command).filter(found -> actor.hasPermission(found.permission())).isPresent()
                && actions.get(action).filter(found -> actor.hasPermission(found.permission())).isPresent();
    }
}
