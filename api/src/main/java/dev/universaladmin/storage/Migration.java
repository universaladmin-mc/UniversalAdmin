package dev.universaladmin.storage;

import java.sql.Connection;
import java.sql.SQLException;

/**
 * One forward-only schema change, applied at most once. Modules register
 * their own migrations during {@link dev.universaladmin.module.Module#onLoad};
 * see docs/architecture/storage.md and docs/development/adding-module.md.
 *
 * <p>{@link #version()} is unique within a {@link #namespace()}, and
 * increases. Extensions and, since 2.0, new built-in modules have a namespace
 * of their own; the shared numbering without one (built-in modules: 1000 and
 * up) goes on only for the modules that already use it.
 */
public interface Migration {

    int version();

    /**
     * Whose numbering {@link #version()} belongs to. An extension returns its
     * own name - lowercase, e.g. its plugin name - and a new built-in module
     * its id ({@code core:schedule}); both number their migrations from 1.
     * They are tracked apart from everyone else's
     * ({@code ua_extension_migrations}), so nobody takes another's number, and
     * one that fails only stops the module it belongs to. The empty default is
     * the numbering shared by UniversalAdmin's older modules
     * ({@code schema_version}), which is what migrations written before API
     * 1.8 use.
     *
     * @since 1.8
     */
    default String namespace() {
        return "";
    }

    String description();

    void migrate(Connection connection) throws SQLException;
}
