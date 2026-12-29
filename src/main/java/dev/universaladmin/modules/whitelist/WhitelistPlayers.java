package dev.universaladmin.modules.whitelist;

import com.destroystokyo.paper.profile.PlayerProfile;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.PlayerRef;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;

/** Who is meant by a typed name - also somebody who has never been on this server, like a friend who is about to join. */
public final class WhitelistPlayers {

    private WhitelistPlayers() {
    }

    /** A known player first; otherwise a Mojang profile lookup, completed asynchronously by Paper. */
    public static CompletableFuture<Optional<PlayerRef>> resolve(String name) {
        Optional<PlayerRef> known = Arguments.knownPlayer(name);
        if (known.isPresent()) {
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
