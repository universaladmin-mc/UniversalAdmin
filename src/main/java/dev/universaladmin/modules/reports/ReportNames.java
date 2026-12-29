package dev.universaladmin.modules.reports;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.network.NetworkMessage;
import java.util.UUID;
import java.util.function.Function;
import org.bukkit.command.CommandSender;

/** What a report calls the players in it to whoever reads it: the real names are on record, not everybody may know them. */
public final class ReportNames {

    private ReportNames() {
    }

    /**
     * {@code report} as {@code reader} may read it.
     *
     * @param asked the player whose reports are shown, {@code null} if they are those about everybody
     */
    public static Report asKnown(Report report, CommandSender reader, PlayerRef asked) {
        return report.calling(PlayerNames.inRecordOf(reader, asked, report.targetId(), report.targetName()),
                reporter(report, reader), handler(report, reader));
    }

    public static String target(Report report, CommandSender reader) {
        return PlayerNames.shownTo(reader, report.targetId(), report.targetName());
    }

    /** Who filed it: a nick is not given up by asking the staff for help. */
    public static String reporter(Report report, CommandSender reader) {
        return PlayerNames.shownTo(reader, report.reporterId(), report.reporterName());
    }

    /** A player in a message from another server ({@code role}, {@code role-id}); one before 2.6 does not say whose name it is. */
    public static Function<CommandSender, String> in(NetworkMessage message, String role) {
        String name = message.get(role, "?");
        String id = message.get(role + "-id", "");
        return id.isEmpty() ? reader -> name : reader -> PlayerNames.shownTo(reader, UUID.fromString(id), name);
    }

    /** Who handles it: whoever gives a report to somebody by the nick does not read the real name on it. */
    private static String handler(Report report, CommandSender reader) {
        return report.handlerId() == null ? report.handlerName()
                : PlayerNames.shownTo(reader, report.handlerId(), report.handlerName());
    }
}
