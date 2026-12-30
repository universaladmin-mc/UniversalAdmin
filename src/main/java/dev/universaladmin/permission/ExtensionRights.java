package dev.universaladmin.permission;

import dev.universaladmin.localization.MessageKey;
import java.util.List;
import java.util.function.Predicate;

/**
 * What the staff ranks may do in the official extensions, for the places that
 * tell it. The permissions themselves are in the lists of the ranks, whether
 * or not the extension is installed: nothing asks for them without it. Told
 * is only what exists on this server.
 */
public final class ExtensionRights {

    /** One line per rank and extension, and the permission that stands for it. */
    private static final List<Line> LINES = List.of(
            new Line("coreprotect", "helper", "lookup"),
            new Line("worldguard", "helper", "view"),
            new Line("voicechat", "helper", "staffgroup"),
            new Line("coreprotect", "moderator", "containers"),
            new Line("worldguard", "moderator", "teleport"),
            new Line("voicechat", "moderator", "manage"),
            new Line("coreprotect", "admin", "rollback"),
            new Line("worldguard", "admin", "members"),
            new Line("minimotd", "admin", "texts"),
            new Line("vault", "owner", "give"),
            new Line("coreprotect", "owner", "rollback.everybody"),
            new Line("worldguard", "owner", "flags"),
            new Line("minimotd", "owner", "reload"),
            new Line("discord", "owner", "manage"));

    private static final List<String> PREFIXES = LINES.stream().map(line -> "universaladmin." + line.extension() + ".").distinct().toList();

    private ExtensionRights() {
    }

    /** Whether an official extension brings this permission, and not UniversalAdmin itself. */
    public static boolean isOne(PermissionNode node) {
        return PREFIXES.stream().anyMatch(node.value()::startsWith);
    }

    /**
     * What {@code rank} may do on top of the lower ones, a text for each extension.
     *
     * @param rank   {@code helper}, {@code moderator}, {@code admin} or {@code owner}
     * @param brings whether the rank has a permission on this server
     * @param exists whether a permission is there, which it is only with its extension
     */
    public static List<MessageKey> of(String rank, Predicate<PermissionNode> brings, Predicate<PermissionNode> exists) {
        return LINES.stream().filter(line -> line.rank().equals(rank) && exists.test(line.node()) && brings.test(line.node()))
                .map(line -> MessageKey.of("team.extensions." + line.extension() + "." + rank)).toList();
    }

    private record Line(String extension, String rank, String permission) {
        PermissionNode node() {
            return PermissionNode.core(extension + "." + permission);
        }
    }
}
