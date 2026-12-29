package dev.universaladmin.modules.moderation;

import java.util.Collection;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.BiFunction;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * What a server list may learn about the players on this server: everything
 * but the hidden ones. A snapshot for one answer of the server.
 *
 * <p>The number is worked out from who is there, not by taking the hidden
 * players off the one that was going to be sent - so nothing is taken off
 * twice when another plugin has left them out already.
 *
 * @param online  how many players are on this server, or were a moment ago:
 *                the server may have counted before somebody left
 * @param visible those of them who are not hidden
 */
record ServerListPlayers(int online, List<Online> visible, Predicate<UUID> hidden) {

    private static final UUID NO_ID = new UUID(0, 0);
    /** What Minecraft lists for players who switched "Allow Server Listings" off, one entry for each. */
    private static final String UNNAMED = "Anonymous Player";

    /** @param named the player's own "Allow Server Listings" */
    record Online(UUID id, String name, boolean named) {
    }

    static ServerListPlayers of(Collection<Online> online, int aMomentAgo, Predicate<UUID> hidden) {
        return new ServerListPlayers(Math.max(online.size(), aMomentAgo), online.stream().filter(player -> !hidden.test(player.id())).toList(), hidden);
    }

    /**
     * The number to show instead of {@code announced}. More than there are on
     * this server is a number of another plugin's own, the network's for
     * example, and stays.
     */
    int count(int announced) {
        return announced > online ? announced : Math.min(announced, visible.size());
    }

    /**
     * Takes the hidden players out of {@code names} and puts others in their
     * place: Minecraft names only some of many players, and one name less
     * than usual would tell that somebody is hidden. Whatever else another
     * plugin has put there stays.
     *
     * @param entry makes an entry of a name and an id
     */
    <T> void replaceHidden(List<T> names, Function<T, UUID> id, Function<T, String> name, BiFunction<String, UUID, T> entry) {
        int before = names.size();
        int[] unnamed = {(int) visible.stream().filter(player -> !player.named()).count()};
        names.removeIf(listed -> NO_ID.equals(id.apply(listed))
                ? UNNAMED.equals(name.apply(listed)) && unnamed[0]-- <= 0
                : hidden.test(id.apply(listed)));

        Set<UUID> listed = names.stream().map(id).collect(Collectors.toSet());
        Stream<T> others = visible.stream()
                .filter(player -> player.named() && !listed.contains(player.id()))
                .map(player -> entry.apply(player.name(), player.id()));
        Stream<T> othersUnnamed = Stream.generate(() -> entry.apply(UNNAMED, NO_ID)).limit(Math.max(0, unnamed[0]));
        names.addAll(Stream.concat(others, othersUnnamed).limit(before - names.size()).toList());
    }
}
