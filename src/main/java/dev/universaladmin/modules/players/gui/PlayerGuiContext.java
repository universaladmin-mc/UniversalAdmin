package dev.universaladmin.modules.players.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.PlayerMenuRegistry;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.players.PlayerService;
import dev.universaladmin.modules.players.inventory.LiveInventoryService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.Optional;
import org.bukkit.entity.Player;

/**
 * The dependencies every Players GUI page needs, bundled into one
 * constructor parameter instead of six repeated across ~10 page classes -
 * the same reasoning {@link GuiFramework} itself already applies to
 * sessions+icons. Not a substitute for the {@code UniversalAdmin platform}
 * anti-pattern ADR-0004 rejects: this is scoped to exactly what the Players
 * GUI needs, not the whole platform. {@link #playerMenu} is how other modules
 * and extensions add buttons to {@link PlayerProfilePage} without the Players
 * module importing them.
 */
record PlayerGuiContext(
        GuiFramework framework,
        MessageService messages,
        TaskScheduler scheduler,
        PlayerService playerService,
        ActionExecutor actionExecutor,
        SettingsService settings,
        PlayerMenuRegistry playerMenu,
        LiveInventoryService liveInventory,
        NetworkService network,
        ServiceRegistry services) {

    /**
     * What speaks against {@code viewer} changing {@code target}'s items,
     * apart from the permission - see {@link ActionExecutor#objection}. A live
     * editor changes them without an action, so it has to ask by itself.
     *
     * @param action what the editor's session is recorded as
     */
    Optional<ActionResult.Failure<Object>> editObjection(Player viewer, ActionId action, ActionTarget target) {
        return actionExecutor.objection(GuiActions.contextFor(viewer), action, target);
    }
}
