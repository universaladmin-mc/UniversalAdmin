package dev.universaladmin.modules.ranks;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.stream.Stream;

/** What the command and the page both say about a member of the staff. */
public final class RankTexts {

    /** Days only: when exactly somebody was here last would give away who is vanished. */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneId.systemDefault());

    private RankTexts() {
    }

    public static String standing(MessageService messages, Standing standing) {
        return messages.get(MessageKey.of(standing.labelKey()));
    }

    /** Where it comes from: the permission of the rank, or what stands in for one. */
    public static String source(MessageService messages, Standing standing) {
        return switch (standing) {
            case OPERATOR -> messages.get(MessageKey.of("ranks.source.operator"));
            case ALL_PERMISSIONS -> messages.get(MessageKey.of("ranks.source.all-permissions"));
            default -> List.of(StaffRank.values()).stream().filter(rank -> rank.standing() == standing).findFirst()
                    .map(rank -> messages.get(MessageKey.of("ranks.source.permission"), rank.node().value())).orElse("");
        };
    }

    /** Whether operators are protected, what that means, and how to change it if they are not. */
    public static List<String> operators(MessageService messages, boolean areProtected) {
        return Stream.of(areProtected ? new String[] {"protected", "protected-means"}
                        : new String[] {"unprotected", "unprotected-means", "unprotected-how", "unprotected-owner"})
                .map(line -> messages.get(MessageKey.of("ranks.operators." + line))).toList();
    }

    public static String day(Instant time) {
        return DAY.format(time);
    }

    /** {@code survival} for {@code server:survival}. */
    public static String server(StaffRecord entry) {
        return entry.server().substring(entry.server().indexOf(':') + 1);
    }
}
