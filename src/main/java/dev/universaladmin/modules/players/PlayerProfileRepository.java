package dev.universaladmin.modules.players;

import dev.universaladmin.storage.Repository;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;

public interface PlayerProfileRepository extends Repository<PlayerProfile, UUID> {

    /**
     * Bounded, filtered, sorted lookup backing the Offline Players/Search/
     * Recently Seen GUI lists - the indexed alternative to loading every
     * profile via {@link #findAll()}. See {@link PlayerSearchQuery}.
     */
    CompletableFuture<List<PlayerProfile>> search(PlayerSearchQuery query);

    /**
     * The player last seen under exactly {@code name} (upper and lower case
     * alike). Two profiles can carry the same name when a player renamed
     * themselves and someone else took the old one - the one seen most
     * recently is who has it now.
     */
    CompletableFuture<Optional<PlayerProfile>> findByName(String name);

    /**
     * Stores the profiles whose id is not in the table yet and leaves every
     * existing profile untouched - for players known from an import who never
     * joined. Completes with the number of profiles added.
     */
    CompletableFuture<Integer> insertIfAbsent(Collection<PlayerProfile> profiles);
}
