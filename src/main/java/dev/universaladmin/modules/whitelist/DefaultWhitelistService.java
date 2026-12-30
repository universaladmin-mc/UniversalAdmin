package dev.universaladmin.modules.whitelist;

import dev.universaladmin.action.Actor;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.scheduler.TaskScheduler;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;

public final class DefaultWhitelistService implements WhitelistService {

    private final WhitelistEntryRepository repository;
    private final TaskScheduler scheduler;

    public DefaultWhitelistService(WhitelistEntryRepository repository, TaskScheduler scheduler) {
        this.repository = repository;
        this.scheduler = scheduler;
    }

    @Override
    public CompletableFuture<List<WhitelistMemberView>> listMembers() {
        // Every Bukkit read happens right here, synchronously, on the calling
        // (main) thread - the repository half below runs on the storage
        // executor and must never touch Bukkit itself.
        List<NativeMember> natives = Bukkit.getWhitelistedPlayers().stream()
                .map(player -> new NativeMember(player.getUniqueId(), PlayerNames.real(player.getUniqueId(), player.getName()), player.isOnline()))
                .toList();
        return repository.findAll().thenApply(entries -> merge(natives, entries));
    }

    private List<WhitelistMemberView> merge(List<NativeMember> natives, List<WhitelistEntry> entries) {
        Map<UUID, WhitelistEntry> byId = entries.stream().collect(Collectors.toMap(WhitelistEntry::playerId, e -> e));
        return natives.stream()
                .map(n -> new WhitelistMemberView(n.id(), nameOf(n, byId.get(n.id())), n.online(), Optional.ofNullable(byId.get(n.id()))))
                .sorted(Comparator.comparing(WhitelistMemberView::playerName, String.CASE_INSENSITIVE_ORDER))
                .toList();
    }

    /**
     * For somebody who is not here Bukkit has the name they were added with,
     * and that is the nick if they had one then. Of a player who never joined
     * it may know none. The entry has the real one.
     */
    private static String nameOf(NativeMember member, WhitelistEntry entry) {
        boolean unknown = member.name() == null || member.name().isBlank();
        if (entry != null && entry.playerName() != null && (unknown || !member.online())) {
            return entry.playerName();
        }
        return unknown ? member.id().toString() : member.name();
    }

    @Override
    public CompletableFuture<Optional<WhitelistEntry>> findEntry(UUID playerId) {
        return repository.findById(playerId);
    }

    @Override
    public CompletableFuture<WhitelistEntry> add(
            UUID playerId, String playerName, Actor actor, String reason, String notes, Instant expiresAt) {
        CompletableFuture<WhitelistEntry> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            OfflinePlayer target = named(playerId, playerName);
            boolean listedBefore = target.isWhitelisted();
            target.setWhitelisted(true);
            WhitelistEntry entry = new WhitelistEntry(playerId, playerName, WhitelistSource.UNIVERSAL_ADMIN,
                    actor.playerId(), actor.displayName(), Instant.now(), blankToNull(reason), blankToNull(notes), expiresAt);
            repository.save(entry).whenComplete((saved, error) -> {
                if (error != null) {
                    if (!listedBefore) {
                        // Without the entry a temporary access would have no end.
                        scheduler.runOnMainThread(() -> target.setWhitelisted(false));
                    }
                    future.completeExceptionally(error);
                } else {
                    future.complete(saved);
                }
            });
        });
        return future;
    }

    @Override
    public CompletableFuture<Void> remove(UUID playerId) {
        CompletableFuture<Void> future = new CompletableFuture<>();
        scheduler.runOnMainThread(() -> {
            OfflinePlayer target = Bukkit.getOfflinePlayer(playerId);
            target.setWhitelisted(false);
            repository.deleteById(playerId).whenComplete((ignored, error) -> {
                if (error != null) {
                    future.completeExceptionally(error);
                } else {
                    future.complete(null);
                }
            });
        });
        return future;
    }

    /** The player with their name if the server knows it, so that {@code whitelist.json} gets it, too. */
    private static OfflinePlayer named(UUID playerId, String playerName) {
        if (playerName == null || playerName.isBlank()) {
            return Bukkit.getOfflinePlayer(playerId);
        }
        OfflinePlayer cached = Bukkit.getOfflinePlayerIfCached(playerName);
        if (cached != null && cached.getUniqueId().equals(playerId)) {
            return cached;
        }
        // In offline mode the id follows from the name, so asking by name
        // looks nothing up - and unlike by id, the player then has one.
        boolean offlineId = !Bukkit.getOnlineMode()
                && playerId.equals(UUID.nameUUIDFromBytes(("OfflinePlayer:" + playerName).getBytes(StandardCharsets.UTF_8)));
        return offlineId ? Bukkit.getOfflinePlayer(playerName) : Bukkit.getOfflinePlayer(playerId);
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value;
    }

    private record NativeMember(UUID id, String name, boolean online) {
    }
}
