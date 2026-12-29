package dev.universaladmin.modules.ranks;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.module.ModuleRegistry;
import dev.universaladmin.module.ModuleState;
import java.util.List;
import java.util.logging.Logger;

/**
 * Without the module there is no {@link RankGuard}: everybody can act against
 * everybody again, as before there were ranks. Whoever relies on them has to
 * hear that, and "unknown command" would not tell them.
 */
public final class RanksFailure {

    private RanksFailure() {
    }

    /** Called once every module had its turn: says it if the ranks are not running. */
    public static void announce(ModuleRegistry modules, CommandRegistry commands, Logger logger) {
        if (modules.state(RanksModule.ID) != ModuleState.FAILED) {
            return;
        }
        logger.severe("THE STAFF RANKS ARE NOT RUNNING - the error is above. Nobody is protected: a helper can act against an admin or "
                + "an operator. The ranks (uarank.*) bring no permissions either. Everything else works. Fix the error and restart.");
        commands.register(new NotRunning());
    }

    /** {@code /admin ranks} while the real one is missing. */
    private static final class NotRunning extends BaseAdminCommand {

        NotRunning() {
            super("ranks", RanksPermissions.VIEW, MessageKey.of("commands.ranks.usage"), MessageKey.of("commands.ranks.description"));
        }

        @Override
        public void execute(CommandInvocation invocation) {
            invocation.reply("ranks.not-running");
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            return List.of();
        }
    }
}
