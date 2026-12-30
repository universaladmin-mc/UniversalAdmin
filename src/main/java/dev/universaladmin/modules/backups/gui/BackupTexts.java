package dev.universaladmin.modules.backups.gui;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.backups.BackupCause;
import dev.universaladmin.modules.backups.BackupSummary;
import dev.universaladmin.modules.backups.BackupTimes;
import dev.universaladmin.modules.backups.DeathDrops;
import dev.universaladmin.modules.backups.RestoreOrder;
import dev.universaladmin.modules.backups.RestoreOutcome;
import dev.universaladmin.modules.backups.RestoreScope;
import dev.universaladmin.status.Nicks;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** How a backup is described on every page - its icon, its name and the lines below. */
final class BackupTexts {

    private final MessageService messages;

    BackupTexts(MessageService messages) {
        this.messages = messages;
    }

    static Material icon(BackupCause cause) {
        return switch (cause) {
            case DEATH -> Material.SKELETON_SKULL;
            case QUIT -> Material.DARK_OAK_DOOR;
            case JOIN -> Material.OAK_DOOR;
            case WORLD_CHANGE -> Material.GRASS_BLOCK;
            case INTERVAL -> Material.CLOCK;
            case CLEAR -> Material.LAVA_BUCKET;
            case STAFF_MODE -> Material.BLAZE_ROD;
            case RESTORE -> Material.RECOVERY_COMPASS;
            case MANUAL -> Material.WRITABLE_BOOK;
        };
    }

    Component cause(BackupCause cause) {
        return text("backups.cause." + cause.key());
    }

    /** What {@code viewer} may read a backup of {@code asked} as, or of whoever it is of if that is {@code null}. */
    static BackupSummary readableBy(Player viewer, PlayerRef asked, BackupSummary backup) {
        return backup.calling(PlayerNames.inRecordOf(viewer, asked, backup.playerId(), backup.playerName()));
    }

    static RestoreOrder readableBy(Player viewer, PlayerRef asked, RestoreOrder order) {
        return order.calling(PlayerNames.inRecordOf(viewer, asked, order.playerId(), order.playerName()));
    }

    /** What was in it, where, when and why - the same everywhere. */
    List<Component> describe(Player viewer, BackupSummary backup) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("backups.gui.field.time", BackupTimes.age(backup.createdAt()), BackupTimes.date(backup.createdAt())));
        BackupSummary.Place place = backup.place();
        if (place.hasPosition()) {
            lines.add(text("backups.gui.field.place", place.world(), block(place.x()), block(place.y()), block(place.z())));
        } else if (place.world() != null) {
            lines.add(text("backups.gui.field.world", place.world()));
        }
        if (place.server() != null) {
            lines.add(text("backups.gui.field.server", place.server()));
        }
        BackupSummary.Counts counts = backup.counts();
        lines.add(counts.slots() == 0 ? text("backups.gui.field.items-none")
                : text("backups.gui.field.items", String.valueOf(counts.items()), String.valueOf(counts.slots())));
        lines.add(text("backups.gui.field.ender-chest", String.valueOf(counts.enderSlots())));
        lines.add(text("backups.gui.field.level", String.valueOf(backup.vitals().level())));
        BackupSummary.Death death = backup.death();
        if (death != null) {
            // The message names everybody as they were called then, the killer is on record by the real name.
            boolean mayKnow = viewer.hasPermission(Nicks.SEE_REAL_NAME.value());
            boolean told = death.message() != null && (mayKnow || death.message().contains(backup.playerName()));
            if (told) {
                lines.add(text("backups.gui.field.death", death.message()));
            }
            if (death.killer() != null && (mayKnow || told && death.message().contains(death.killer()))) {
                lines.add(text("backups.gui.field.killer", death.killer()));
            }
        }
        if (backup.takenBy() != null) {
            lines.add(text("backups.gui.field.taken-by", backup.takenBy()));
        }
        lines.addAll(warnings(backup));
        return lines;
    }

    /** What makes a restore give out something a second time, or something never earned. */
    List<Component> warnings(BackupSummary backup) {
        List<Component> lines = new ArrayList<>();
        BackupSummary.Death death = backup.death();
        if (death != null && death.drops() == DeathDrops.KEPT) {
            lines.add(text("backups.gui.warning.kept"));
        }
        if (death != null && death.drops() == DeathDrops.TAKEN) {
            lines.add(text("backups.gui.warning.taken"));
        }
        if (backup.vitals().creative()) {
            lines.add(text("backups.gui.warning.creative"));
        }
        if (backup.restores() > 0 && backup.restoredAt() != null) {
            lines.add(text("backups.gui.warning.restored", backup.restoredBy() == null ? "?" : backup.restoredBy(),
                    BackupTimes.age(backup.restoredAt())));
        }
        if (backup.handedOut() > 0) {
            lines.add(text("backups.gui.warning.items-given", String.valueOf(backup.handedOut())));
        }
        return lines;
    }

    /** What a waiting restore is and what it waits for, for the button that calls it off. */
    List<Component> describe(RestoreOrder order, RestoreOutcome.Until until) {
        List<Component> lines = new ArrayList<>();
        lines.add(text("backups.gui.waiting.what", String.valueOf(order.backupId()), scope(order.scope())));
        lines.add(text("backups.gui.waiting.who", order.requestedBy(), BackupTimes.age(order.requestedAt())));
        lines.add(switch (until) {
            case JOIN -> text("backups.gui.waiting.until-join");
            case OTHER_SERVER -> text("backups.gui.waiting.until-server", order.server());
            case RESPAWN -> text("backups.gui.waiting.until-respawn");
            case STAFF_MODE_LEFT -> text("backups.gui.waiting.until-staff-mode");
        });
        return lines;
    }

    /** The scope as a message argument. */
    Object scope(RestoreScope scope) {
        return MessageService.markup(messages.get(MessageKey.of("backups.scope." + scope.key())));
    }

    private static String block(double coordinate) {
        return String.valueOf((int) Math.floor(coordinate));
    }

    Component text(String key, Object... args) {
        return ComponentMessages.render(messages.get(MessageKey.of(key), args));
    }
}
