package dev.universaladmin.modules.reports;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import org.bukkit.command.CommandSender;

/** What a report calls the two players to whoever reads it: the real names are on record, not everybody may know them. */
public final class ReportNames {

    private ReportNames() {
    }

    public static String target(Report report, CommandSender reader) {
        return target(report, reader, null);
    }

    /** @param asked the player whose reports are shown, {@code null} if they are those about everybody */
    public static String target(Report report, CommandSender reader, PlayerRef asked) {
        return PlayerNames.shownTo(reader, asked, report.targetId(), report.targetName());
    }

    /** Who filed it: a nick is not given up by asking the staff for help. */
    public static String reporter(Report report, CommandSender reader) {
        return PlayerNames.shownTo(reader, report.reporterId(), report.reporterName());
    }
}
