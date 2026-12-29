package dev.universaladmin.player;

import java.time.Clock;
import java.time.Duration;
import org.bukkit.NamespacedKey;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.entity.EntityDamageEvent;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;
import org.bukkit.persistence.PersistentDataType;
import org.bukkit.util.BoundingBox;

/**
 * Nobody dies because UniversalAdmin took their flight away in the air:
 * leaving staff mode, or flight switched off by staff. The fall that follows
 * does no damage - one fall, and only within half a minute.
 *
 * <p>Kept in the player's own data, not in memory: whoever leaves the server
 * while flying in staff mode is saved in the air and falls when they are
 * back.
 */
public final class SoftLanding implements Listener {

    static final NamespacedKey KEY = NamespacedKey.fromString("universaladmin:soft-landing");

    /** Longer than any fall from the highest place of a world to its bottom. */
    static final Duration TIME = Duration.ofSeconds(30);

    /** In blocks. Far less than a fall that hurts. */
    private static final double BELOW_THE_FEET = 0.1;

    private final Clock clock;

    public SoftLanding() {
        this(Clock.systemUTC());
    }

    SoftLanding(Clock clock) {
        this.clock = clock;
    }

    /**
     * Runs {@code change}, which may end the player's flight, and lets them
     * land softly if it did. Main thread only.
     */
    public static void after(Player player, Runnable change) {
        boolean flying = player.isFlying();
        change.run();
        if (flying && !player.isFlying()) {
            player.setFallDistance(0);
            begin(player, Clock.systemUTC());
        }
    }

    private static void begin(Player player, Clock clock) {
        player.getPersistentDataContainer().set(KEY, PersistentDataType.LONG, clock.millis());
    }

    @EventHandler(priority = EventPriority.LOW, ignoreCancelled = true)
    public void onFall(EntityDamageEvent event) {
        if (event.getCause() != EntityDamageEvent.DamageCause.FALL || !(event.getEntity() instanceof Player player)) {
            return;
        }
        Long since = player.getPersistentDataContainer().get(KEY, PersistentDataType.LONG);
        if (since == null) {
            return;
        }
        player.getPersistentDataContainer().remove(KEY);
        if (clock.millis() - since <= TIME.toMillis()) {
            event.setCancelled(true);
        }
    }

    /** Whoever landed long ago leaves without it, or the next join in the air would start its time again. */
    @EventHandler
    public void onQuit(PlayerQuitEvent event) {
        Player player = event.getPlayer();
        Long since = player.getPersistentDataContainer().get(KEY, PersistentDataType.LONG);
        if (since != null && clock.millis() - since > TIME.toMillis()) {
            player.getPersistentDataContainer().remove(KEY);
        }
    }

    /** Back in the air where they left: the fall begins now. */
    @EventHandler
    public void onJoin(PlayerJoinEvent event) {
        Player player = event.getPlayer();
        if (!player.getPersistentDataContainer().has(KEY, PersistentDataType.LONG)) {
            return;
        }
        if (hasGroundBelow(player)) {
            player.getPersistentDataContainer().remove(KEY);
        } else {
            begin(player, clock);
        }
    }

    /**
     * Asks the world, not {@link org.bukkit.entity.Entity#isOnGround()}: that is what the client said last, or
     * the game's own {@code /tp}, which puts everybody "on the ground" wherever it leads. It is saved with the
     * player, so whoever left right after a teleport into the air would come back without their soft landing.
     * If the world cannot tell, there is no ground: one fall without damage is the smaller mistake.
     */
    private static boolean hasGroundBelow(Player player) {
        BoundingBox body = player.getBoundingBox();
        return player.wouldCollideUsing(new BoundingBox(
                body.getMinX(), body.getMinY() - BELOW_THE_FEET, body.getMinZ(),
                body.getMaxX(), body.getMinY(), body.getMaxZ()));
    }
}
