package dev.universaladmin.storage.backup;

import java.nio.file.Path;

/**
 * @param folder       the finished copy
 * @param bytes        its size
 * @param withDatabase {@code false} if the database is on a MySQL/MariaDB server
 */
public record BackupResult(Path folder, long bytes, boolean withDatabase) {
}
