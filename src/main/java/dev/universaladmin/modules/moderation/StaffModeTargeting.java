package dev.universaladmin.modules.moderation;

import java.util.Collection;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;
import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Player;
import org.bukkit.util.BoundingBox;
import org.bukkit.util.RayTraceResult;
import org.bukkit.util.Vector;

/**
 * Who a Staff Mode player is aiming at - shared by the "looking at" actionbar
 * ({@link StaffModeTargetTracker}) and the tools themselves
 * ({@link StaffModeGuardListener}), so a tool always acts on exactly the
 * player the actionbar names, at any distance up to
 * {@link ModerationSettings#STAFFMODE_TARGET_RANGE_BLOCKS}.
 *
 * <p>The player whose body the crosshair is on, the nearest one if several
 * stand behind each other - as the game itself decides whom a click hits,
 * but at any distance and through walls, which {@link Player#getTargetEntity(int)}
 * does not do. Far away a body is thinner than the crosshair: only if the
 * crosshair is on nobody, the player closest to it counts, as long as that
 * is within {@link #TOLERANCE_DEGREES}.
 */
final class StaffModeTargeting {

    /**
     * How far beside a body the crosshair may be: about its own size on the
     * screen. A hand's width next to somebody a few blocks away, three and a
     * half blocks at a hundred.
     */
    static final double TOLERANCE_DEGREES = 2.0;

    /** Enough for the two points in {@link #angleBeside} to stop moving. */
    private static final int ROUNDS = 10;

    private StaffModeTargeting() {
    }

    static Player targetedPlayer(Player staff, double range) {
        double rangeSquared = range * range;
        Location eye = staff.getEyeLocation();
        // Nobody the staff member may not see: a vanished player must not be named by the actionbar.
        List<? extends Player> candidates = Bukkit.getOnlinePlayers().stream()
                .filter(player -> !player.getUniqueId().equals(staff.getUniqueId())
                        && player.getWorld().equals(staff.getWorld())
                        && staff.canSee(player)
                        && eye.distanceSquared(player.getEyeLocation()) <= rangeSquared)
                .toList();
        return StaffModeTargeting.<Player>inCrosshair(eye.toVector(), eye.getDirection(), candidates, Player::getBoundingBox)
                .orElse(null);
    }

    /**
     * Whichever of {@code candidates} the line from {@code eye} in
     * {@code direction} hits first; if it hits nobody, the one it passes
     * closest to.
     */
    static <T> Optional<T> inCrosshair(
            Vector eye, Vector direction, Collection<? extends T> candidates, Function<? super T, BoundingBox> bodyOf) {
        Vector line = direction.clone().normalize();
        T hit = null;
        double hitDistance = Double.POSITIVE_INFINITY;
        T beside = null;
        double besideAngle = Math.toRadians(TOLERANCE_DEGREES);
        for (T candidate : candidates) {
            BoundingBox body = bodyOf.apply(candidate);
            double distance = distanceTo(body, eye, line);
            if (distance < hitDistance) {
                hit = candidate;
                hitDistance = distance;
            } else if (hit == null) {
                double angle = angleBeside(body, eye, line);
                if (angle < besideAngle) {
                    beside = candidate;
                    besideAngle = angle;
                }
            }
        }
        return Optional.ofNullable(hit != null ? hit : beside);
    }

    /** How far away the line meets {@code body}; infinite if it does not. */
    private static double distanceTo(BoundingBox body, Vector eye, Vector line) {
        if (body.contains(eye)) {
            // Somebody in the same place, for example after teleporting to them: a click hits them, too.
            return 0;
        }
        RayTraceResult result = body.rayTrace(eye, line, Double.MAX_VALUE);
        return result == null ? Double.POSITIVE_INFINITY : result.getHitPosition().distance(eye);
    }

    /** The angle between the line and the part of {@code body} closest to it; infinite if that is behind the eye. */
    private static double angleBeside(BoundingBox body, Vector eye, Vector line) {
        // The point of the line closest to the body, then the point of the body closest to that one, and so on.
        Vector onBody = body.getCenter();
        double along = 0;
        double gap = 0;
        for (int round = 0; round < ROUNDS; round++) {
            along = onBody.clone().subtract(eye).dot(line);
            if (along <= 0) {
                return Double.POSITIVE_INFINITY;
            }
            Vector onLine = eye.clone().add(line.clone().multiply(along));
            onBody = new Vector(
                    Math.clamp(onLine.getX(), body.getMinX(), body.getMaxX()),
                    Math.clamp(onLine.getY(), body.getMinY(), body.getMaxY()),
                    Math.clamp(onLine.getZ(), body.getMinZ(), body.getMaxZ()));
            gap = onLine.distance(onBody);
        }
        return Math.atan2(gap, along);
    }
}
