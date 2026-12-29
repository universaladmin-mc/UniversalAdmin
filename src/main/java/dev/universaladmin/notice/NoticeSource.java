package dev.universaladmin.notice;

import java.util.Collection;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.UnaryOperator;

/** Who knows what the notices of one kind are about - asked at the moment they are shown, so nothing outdated is. */
public interface NoticeSource {

    /** Short and fixed, it is stored: {@code warning}. */
    String kind();

    /**
     * Whether players on this server are told at all. While they are not, the
     * notices of this kind wait on - for another server of the network, or
     * until it is switched on again.
     */
    default boolean tellsHere() {
        return true;
    }

    /**
     * The texts for {@code refs}. One that is left out has settled itself - a
     * warning taken back - and is forgotten.
     *
     * @return for each ref what turns "2 days ago" into the line for the
     *         player; run in the player's language
     */
    CompletableFuture<Map<Long, UnaryOperator<String>>> texts(UUID playerId, Collection<Long> refs);
}
