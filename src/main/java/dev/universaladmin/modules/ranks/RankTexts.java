package dev.universaladmin.modules.ranks;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.ExtensionRights;
import dev.universaladmin.permission.PermissionNode;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.Predicate;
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

    /**
     * If the ranks lack what an update could add, and how to add it. Nothing otherwise.
     *
     * @param exists whether a permission is there: what belongs to an extension is not missing on a server without it
     */
    public static List<String> olderRights(MessageService messages, RightsVersion version, Predicate<PermissionNode> exists) {
        boolean lackSomething = StaffRank.OWNER.rights().stream().filter(right -> RankRights.since(right).compareTo(version) > 0)
                .anyMatch(right -> !ExtensionRights.isOne(right) || exists.test(right));
        return !lackSomething ? List.of()
                : List.of(messages.get(MessageKey.of("ranks.rights.older"), version),
                        messages.get(MessageKey.of("ranks.rights.how"), RankRights.NEWEST));
    }

    /** What each rank may do in the extensions that are installed, and nothing about the others. */
    public static List<String> inExtensions(MessageService messages, RightsVersion version, Predicate<PermissionNode> exists) {
        List<String> lines = new ArrayList<>();
        for (StaffRank rank : StaffRank.values()) {
            ExtensionRights.of(rank.name().toLowerCase(Locale.ROOT), rank.rights(version)::contains, exists).forEach(right -> lines.add(
                    messages.get(MessageKey.of("ranks.extensions.entry"), MessageService.markup(standing(messages, rank.standing())),
                    messages.get(right))));
        }
        if (!lines.isEmpty()) {
            lines.addFirst(messages.get(MessageKey.of("ranks.extensions.header")));
        }
        return lines;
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
