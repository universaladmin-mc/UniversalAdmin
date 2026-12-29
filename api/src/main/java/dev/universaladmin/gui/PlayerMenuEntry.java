package dev.universaladmin.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.permission.PermissionNode;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import org.bukkit.entity.Player;

/**
 * One button another module or extension contributes to a player's profile
 * page in the Players module - "Moderate", "Notes", "Reports", or an
 * extension's own "Economy" page. Registered in {@link PlayerMenuRegistry};
 * the Players module renders every entry the viewer may see, without
 * importing (or even knowing about) the contributing module.
 *
 * <p>Like any GUI button, {@link #permission()} only hides the button - the
 * page or action it leads to must authorize on its own.
 *
 * <p>{@code target} is the player by the name the page was opened with, and
 * the page may be about somebody who is offline for this viewer only: a
 * vanished player, or a nicked one who is called by the real name. Ask
 * {@link dev.universaladmin.player.Whereabouts#here} whether they are online -
 * {@code Bukkit.getPlayer} finds them for everybody, and an icon that says so
 * gives them away.
 *
 * <p>An entry that throws costs its own button only (since 2.5): it is left
 * out or shown in grey, and the cause is in the server log once.
 */
public interface PlayerMenuEntry {

    /** Unique, namespaced id such as {@code core:moderation.moderate} or {@code myextension:balance}. */
    String id();

    /** Position among the contributed buttons, ascending; built-ins use multiples of 10 below 1000. */
    default int order() {
        return 1000;
    }

    /**
     * The profile row the button goes in - {@link PlayerMenuGroup#MORE} by
     * default.
     *
     * @since 1.7
     */
    default PlayerMenuGroup group() {
        return PlayerMenuGroup.MORE;
    }

    /** Required to see the button, or {@code null} if anyone who can open the profile may. */
    PermissionNode permission();

    /** Whether the button only makes sense while the target is online (it is hidden otherwise). */
    default boolean requiresOnline() {
        return false;
    }

    /**
     * Whether the button shows on {@code target}'s profile at all - e.g. a
     * "go to their server" button only while they are on another server.
     * {@code true} by default; checked after {@link #permission()} and
     * {@link #requiresOnline()}.
     */
    default boolean visible(Player viewer, PlayerRef target) {
        return true;
    }

    /**
     * The action against {@code target} a click leads to, if it is one: the
     * button is greyed out for a viewer who would be refused it.
     *
     * @since 2.3
     */
    default Optional<ActionId> action(PlayerRef target) {
        return Optional.empty();
    }

    /**
     * This entry as a button on {@code target}'s profile.
     *
     * @since 2.3
     */
    default GuiButton button(Player viewer, PlayerRef target) {
        GuiButton button = new GuiButton(icon(viewer, target), permission(), click -> onClick(click, target));
        return action(target).map(action -> button.against(action, ActionTarget.player(target.id(), target.name()))).orElse(button);
    }

    /** The button's icon and label for {@code viewer}, looking at {@code target}'s profile. */
    GuiItem icon(Player viewer, PlayerRef target);

    /**
     * Looks up what the icon should also say - "Notes (2)" instead of
     * "Notes". The page is drawn with {@link #icon} right away and never
     * waits for this; once it is there, the supplier is asked for the icon
     * to put in its place. The supplier runs on the main thread, in the
     * viewer's language; the lookup must not block it.
     *
     * @return {@code null}, the default, if there is nothing to look up
     * @since 2.5
     */
    default CompletableFuture<Supplier<GuiItem>> detailedIcon(Player viewer, PlayerRef target) {
        return null;
    }

    /** Runs when the button is clicked - typically {@code context.open(new MyPage(..., target))}. */
    void onClick(GuiClickContext context, PlayerRef target);
}
