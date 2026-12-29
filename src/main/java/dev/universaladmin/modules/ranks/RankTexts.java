package dev.universaladmin.modules.ranks;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/** What the command and the page both say about a member of the staff. */
public final class RankTexts {

    /** Days only: when exactly somebody was here last would give away who is vanished. */
    private static final DateTimeFormatter DAY = DateTimeFormatter.ISO_LOCAL_DATE.withZone(ZoneId.systemDefault());

    /** Enough to recognise the pattern, few enough for a tooltip. */
    private static final int MOST_NAMED = 5;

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

    /** If the ranks lack what an update could add, and how to add it. Nothing otherwise. */
    public static List<String> olderRights(MessageService messages, RightsVersion version) {
        return version.compareTo(RankRights.NEWEST) >= 0 ? List.of()
                : List.of(messages.get(MessageKey.of("ranks.rights.older"), version),
                        messages.get(MessageKey.of("ranks.rights.how"), RankRights.NEWEST));
    }

    /** What the owner should look at: nobody is known as owner, or a rank makes somebody less than they are. Usually nothing. */
    public static List<String> advice(MessageService messages, StaffDirectory staff) {
        List<String> lines = new ArrayList<>();
        if (staff.ownerless()) {
            lines.add(messages.get(MessageKey.of("ranks.advice.no-owner")));
        }
        List<StaffDirectory.HeldDown> heldDown = staff.heldDown();
        for (StaffDirectory.HeldDown entry : heldDown.subList(0, Math.min(heldDown.size(), MOST_NAMED))) {
            lines.add(messages.get(MessageKey.of(entry.power() == Standing.OPERATOR ? "ranks.advice.operator" : "ranks.advice.all-permissions"),
                    entry.member().name(), MessageService.markup(standing(messages, entry.member().standing()))));
        }
        if (heldDown.size() > MOST_NAMED) {
            lines.add(messages.get(MessageKey.of("ranks.advice.more"), heldDown.size() - MOST_NAMED));
        }
        if (!heldDown.isEmpty()) {
            lines.add(messages.get(MessageKey.of("ranks.advice.owner-instead")));
        }
        return lines;
    }

    public static String day(Instant time) {
        return DAY.format(time);
    }

    /** {@code survival} for {@code server:survival}. */
    public static String server(StaffRecord entry) {
        return entry.server().substring(entry.server().indexOf(':') + 1);
    }
}
