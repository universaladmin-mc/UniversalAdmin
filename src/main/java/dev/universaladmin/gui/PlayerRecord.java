package dev.universaladmin.gui;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * What is in force against a player, in a few words - the Moderation module
 * offers it as a service, the profile and the reports put it behind the
 * player's name.
 */
public interface PlayerRecord {

    /** Whether {@code viewer} may know at all. */
    boolean visibleTo(Player viewer);

    /**
     * Looks it up, for players who are offline as well. The supplier belongs
     * on the main thread, in the language of whoever reads it.
     */
    CompletableFuture<Supplier<Standing>> of(UUID playerId);

    /**
     * @param text    "muted 2d 6h", "no active punishment"
     * @param inForce whether something limits the player right now
     * @param lines   each punishment in force: what, why and by whom
     */
    record Standing(Component text, boolean inForce, List<Component> lines) {

        public Standing {
            lines = List.copyOf(lines);
        }
    }
}
