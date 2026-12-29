package dev.universaladmin.modules.moderation;

import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.Predicate;

/**
 * What a server list may learn about the players on this server: everything
 * but the hidden ones. A snapshot for one answer of the server.
 *
 * <p>The number is worked out from who is there, not by taking the hidden
 * players off the one that was going to be sent - so nothing is taken off
 * twice when another plugin has left them out already.
 *
 * @param online  how many players are on this server
 * @param visible how many of them are not hidden
 * @param unnamed how many of the visible ones do not want to be listed by name
 */
record ServerListPlayers(int online, int visible, int unnamed, Predicate<UUID> hidden) {

    private static final UUID NO_ID = new UUID(0, 0);
    /** What Minecraft lists for players who switched "Allow Server Listings" off, one entry for each. */
    private static final String UNNAMED = "Anonymous Player";

    /** @param named the player's own "Allow Server Listings" */
    record Online(UUID id, boolean named) {
    }

    static ServerListPlayers of(Collection<Online> online, Predicate<UUID> hidden) {
        List<Online> visible = online.stream().filter(player -> !hidden.test(player.id())).toList();
        return new ServerListPlayers(online.size(), visible.size(), (int) visible.stream().filter(player -> !player.named()).count(), hidden);
    }

    /**
     * The number to show instead of {@code announced}. More than there are on
     * this server is a number of another plugin's own, the network's for
     * example, and stays.
     */
    int count(int announced) {
        return announced > online ? announced : Math.min(announced, visible);
    }

    /** Takes the hidden players out of {@code names}. Whatever else another plugin has put there stays. */
    <T> void removeFrom(List<T> names, Function<T, UUID> id, Function<T, String> name) {
        int[] left = {unnamed};
        names.removeIf(entry -> NO_ID.equals(id.apply(entry))
                ? UNNAMED.equals(name.apply(entry)) && left[0]-- <= 0
                : hidden.test(id.apply(entry)));
    }
}
