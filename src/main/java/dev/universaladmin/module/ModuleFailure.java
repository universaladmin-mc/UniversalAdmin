package dev.universaladmin.module;

import dev.universaladmin.storage.MigrationRunner;
import java.util.Arrays;
import java.util.Set;

/**
 * Why a module is {@link ModuleState#FAILED} - what {@code /admin doctor}
 * tells besides the stack trace in the log.
 *
 * @param missing the modules it needs that are not running, empty for the other reasons
 * @param error   what was thrown, {@code null} for {@link Reason#DEPENDENCY}
 */
public record ModuleFailure(Reason reason, Set<ModuleId> missing, Throwable error) {

    public enum Reason {
        /** A module it depends on is not there or did not start itself. */
        DEPENDENCY,
        /** Its own database migrations did not all run. */
        TABLES,
        /** It threw while it loaded or enabled. */
        ERROR
    }

    public ModuleFailure {
        missing = Set.copyOf(missing);
    }

    static ModuleFailure dependency(Set<ModuleId> missing) {
        return new ModuleFailure(Reason.DEPENDENCY, missing, null);
    }

    /**
     * An extension that registers after the start sets up its tables while it
     * loads, so where the exception comes from tells the two apart.
     */
    static ModuleFailure of(Throwable error) {
        return new ModuleFailure(fromMigration(error) ? Reason.TABLES : Reason.ERROR, Set.of(), error);
    }

    private static boolean fromMigration(Throwable error) {
        Throwable cause = error;
        for (int depth = 0; depth < 20 && cause != null; depth++, cause = cause.getCause()) {
            if (Arrays.stream(cause.getStackTrace()).anyMatch(frame -> frame.getClassName().equals(MigrationRunner.class.getName()))) {
                return true;
            }
        }
        return false;
    }
}
