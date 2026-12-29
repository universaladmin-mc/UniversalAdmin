package dev.universaladmin.status;

import dev.universaladmin.localization.MessageKey;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;

/**
 * Who has which staff rank - for displays such as tab lists, name tags and
 * staff lists. Provided by the Ranks module through the
 * {@link dev.universaladmin.core.ServiceRegistry}; absent if that module could
 * not start, in which case nobody has a rank.
 *
 * <p>Only ranks somebody was given ({@code uarank.moderator} and so on):
 * operators and holders of {@code *} have none. In network mode the highest
 * rank on any server counts, and players who are offline are known, too, from
 * the last time they were seen with it.
 *
 * <p>Somebody who plays under a nick keeps their rank here. A display must not
 * give them away with it: ask {@link Nicks#nick} first, and show no rank for
 * a nicked player - as the Placeholders extension does.
 *
 * <p>Whether somebody may act against somebody else is not decided here - run
 * the action, or ask {@link dev.universaladmin.action.ActionExecutor#objection}.
 *
 * <p>Every method answers from memory and is safe to call from any thread. A
 * rank that was just given or taken away shows after a few seconds.
 *
 * @since 2.4
 */
public interface StaffRanks {

    /** The rank of a player, empty for everybody who has none. */
    Optional<Rank> rank(UUID playerId);

    /** Everybody with a rank, highest rank first, online or not. */
    List<Member> members();

    /** The ranks, lowest first. */
    enum Rank {
        HELPER, MODERATOR, ADMIN, OWNER;

        /** {@code helper}, {@code moderator}, {@code admin} or {@code owner} - the same in every language. */
        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        /** What it is called in the language files, colored. */
        public MessageKey label() {
            return MessageKey.of("ranks.standing." + id());
        }
    }

    /** @param name what they were called when they were last seen */
    record Member(UUID playerId, String name, Rank rank) {
    }
}
