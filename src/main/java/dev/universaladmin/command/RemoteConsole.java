package dev.universaladmin.command;

import dev.universaladmin.localization.MessageKey;
import org.bukkit.Bukkit;
import org.bukkit.command.RemoteConsoleCommandSender;

/** For commands whose answer takes a moment. */
public final class RemoteConsole {

    private RemoteConsole() {
    }

    /**
     * Who gets to read the result. A remote console (RCON) hangs up as soon as
     * the command has returned, long before the answer is there: it is told
     * where to look, and the console prints the rest into the log.
     *
     * @param inLog tells the remote console that the answer will be in the server log
     */
    public static CommandInvocation reader(CommandInvocation invocation, MessageKey inLog) {
        if (!(invocation.sender() instanceof RemoteConsoleCommandSender)) {
            return invocation;
        }
        invocation.reply(inLog);
        return new CommandInvocation(Bukkit.getConsoleSender(), invocation.actor(), invocation.label(), invocation.args(),
                invocation.environment());
    }
}
