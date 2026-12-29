package dev.universaladmin.modules.schedule;

import java.util.Arrays;
import java.util.Locale;
import java.util.Optional;
import org.bukkit.Material;

/** What a task can do - one entry of the "What should happen?" menu. Texts are {@code schedule.kind.<id>}. */
public enum TaskKind {

    ANNOUNCEMENT(Material.WRITABLE_BOOK),
    RESTART(Material.RECOVERY_COMPASS),
    STOP(Material.REDSTONE_BLOCK),
    MAINTENANCE(Material.IRON_DOOR),
    CLEAR_CHAT(Material.PAPER),
    CLEAR_ENTITIES(Material.LAVA_BUCKET),
    WORLD(Material.GRASS_BLOCK),
    COMMANDS(Material.COMMAND_BLOCK);

    private final Material icon;

    TaskKind(Material icon) {
        this.icon = icon;
    }

    public Material icon() {
        return icon;
    }

    /** As stored in the database and used in language keys, e.g. {@code clear-entities}. */
    public String id() {
        return name().toLowerCase(Locale.ROOT).replace('_', '-');
    }

    public String messageKey() {
        return "schedule.kind." + id();
    }

    public static Optional<TaskKind> byId(String id) {
        return Arrays.stream(values()).filter(kind -> kind.id().equals(id)).findFirst();
    }
}
