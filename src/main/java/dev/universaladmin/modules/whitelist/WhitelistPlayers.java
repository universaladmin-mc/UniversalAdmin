package dev.universaladmin.modules.whitelist;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.status.Nicks;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;

/** Who is meant by a typed name - also somebody who has never been on this server, like a friend who is about to join. */
public final class WhitelistPlayers {

    private WhitelistPlayers() {
    }

    /**
     * A known player first, by the name {@code asker} used; otherwise a Mojang
     * profile lookup, completed asynchronously by Paper. Nobody for the nick
     * of somebody who has left: whoever types that means the player they saw,
     * and Mojang would answer with a stranger.
     */
    public static CompletableFuture<Optional<PlayerRef>> resolve(CommandSender asker, String name) {
        Optional<PlayerRef> known = Arguments.knownPlayer(name).map(found -> PlayerNames.asTyped(asker, name, found));
        if (known.isPresent() || left(name).isPresent()) {
            return CompletableFuture.completedFuture(known);
        }
        PlayerProfile profile;
        try {
            profile = Bukkit.createProfile(name);
        } catch (IllegalArgumentException e) {
            // Too long, or characters no account has.
            return CompletableFuture.completedFuture(Optional.empty());
        }
        return profile.update().thenApply(completed -> completed.getId() == null || completed.getName() == null
                ? Optional.<PlayerRef>empty()
                : Optional.of(new PlayerRef(completed.getId(), completed.getName())));
    }

    /** Whose nick {@code name} is, if that is why {@link #resolve} found nobody - for whoever may know it. */
    public static Optional<String> behind(CommandSender asker, String name) {
        return left(name).filter(nick -> PlayerNames.mayKnow(asker, nick.playerId())).map(Nicks.Nick::realName);
    }

    private static Optional<Nicks.Nick> left(String name) {
        return UniversalAdminProvider.find().flatMap(platform -> platform.services().get(Nicks.class))
                .flatMap(nicks -> nicks.keptByName(name));
    }

    /** What {@code player} can be looked up by. Somebody nicked has two names, and nothing says that these belong together. */
    public static Stream<PlayerRef> namesOf(OfflinePlayer player) {
        UUID id = player.getUniqueId();
        // The name the server saved for somebody who has left may be a nick, see PlayerNames#of.
        return Stream.of(PlayerNames.of(id), player.isOnline() ? player.getName() : id.toString())
                .filter(name -> !name.equals(id.toString())).distinct().map(name -> new PlayerRef(id, name));
    }

    /** The players of {@code known} whose name contains {@code typed} - only the one it is, if it is somebody's whole name. */
    public static List<PlayerRef> matching(Collection<PlayerRef> known, String typed, int max) {
        String needle = typed.toLowerCase(Locale.ROOT);
        List<PlayerRef> matches = known.stream()
                .filter(player -> player.name() != null && player.name().toLowerCase(Locale.ROOT).contains(needle))
                .sorted(Comparator.comparing(PlayerRef::name, String.CASE_INSENSITIVE_ORDER))
                .toList();
        return matches.stream().filter(player -> player.name().equalsIgnoreCase(typed)).findFirst().map(List::of)
                .orElseGet(() -> matches.stream().limit(max).toList());
    }
}
