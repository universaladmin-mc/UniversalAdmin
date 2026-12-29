package dev.universaladmin.modules.moderation;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.modules.moderation.alts.AltMatch;
import dev.universaladmin.modules.moderation.alts.AltService;
import dev.universaladmin.permission.PermissionNode;
import java.net.InetAddress;
import java.util.List;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Who else an IP ban would lock out, to say so before it happens: whoever
 * plays from the same address right now and - with alt detection on - who did
 * lately.
 */
public final class IpBanReach {

    /** Who may see addresses may know who shares one (the players module's permission). */
    private static final PermissionNode SEES_ADDRESSES = PermissionNode.core("players.ip");

    /**
     * @param others  names of the others, sorted
     * @param named   whether the viewer may know who they are, not only how many
     * @param viewer  whether the viewer plays from that address, too
     */
    public record Reach(List<String> others, boolean named, boolean viewer) {

        public static final Reach UNKNOWN = new Reach(List.of(), false, false);
    }

    private final AltService alts;

    public IpBanReach(AltService alts) {
        this.alts = alts;
    }

    /** On the main thread. {@link Reach#UNKNOWN} if {@code targetId} is not on this server - the ban is refused then anyway. */
    public CompletableFuture<Reach> of(UUID targetId, Player viewer) {
        Player target = Bukkit.getPlayer(targetId);
        String address = target == null ? null : PunishmentEnforcer.addressOf(target);
        if (address == null) {
            return CompletableFuture.completedFuture(Reach.UNKNOWN);
        }
        boolean named = viewer.hasPermission(SEES_ADDRESSES.value()) || viewer.hasPermission(ModerationPermissions.ALTS.value());
        TreeSet<String> names = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Player player : Bukkit.getOnlinePlayers()) {
            // Somebody the viewer cannot see is not given away by the number either.
            if (!player.equals(viewer) && !player.equals(target) && viewer.canSee(player) && address.equals(PunishmentEnforcer.addressOf(player))) {
                names.add(PlayerNames.real(player));
            }
        }
        boolean same = address.equals(PunishmentEnforcer.addressOf(viewer));
        InetAddress stored = target.getAddress().getAddress();
        UUID viewerId = viewer.getUniqueId();
        // Without the database the ones who are here right now are still worth a warning.
        return alts.accountsAt(stored).exceptionally(error -> List.of()).thenApply(accounts -> {
            accounts.stream().filter(account -> !account.playerId().equals(targetId) && !account.playerId().equals(viewerId))
                    .map(AltMatch::name).forEach(names::add);
            return new Reach(List.copyOf(names), named, same);
        });
    }
}
