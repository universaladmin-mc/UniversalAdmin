package dev.universaladmin.modules.moderation;

import dev.universaladmin.gui.StatusToggleRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Runs periodically (see {@code ModerationModule#onEnable}'s repeating
 * task) for every online, Staff-Mode-active player: refreshes whichever
 * status-aware tool is currently held to show whoever is in the staff
 * member's crosshair (see {@link StaffToolItems#updateHeldTool}), sends a
 * persistent actionbar naming the same target, and calls
 * {@link StaffToolItems#restoreIfTampered} as the tool-kit tampering
 * backstop - see that method's javadoc for why this isn't the primary
 * defense (that's {@link StaffModeGuardListener}'s click/drag/drop
 * cancellation).
 *
 * <p>Re-renders the held tool/actionbar every tick a target exists rather
 * than only on target-change, so a status flip (e.g. freezing the very
 * player being looked at while holding the Freeze Tool) shows up within one
 * tick instead of requiring the staff member to look away and back - cheap
 * enough given how few players are ever in Staff Mode at once. Resending the
 * actionbar this often also keeps Minecraft's own fade-out timer from ever
 * expiring, which is what makes it read as "persistent" to the player.
 */
final class StaffModeTargetTracker {

    /** A little longer than the tracker's period, so the status line never slips in between. */
    private static final Duration STATUS_LINE_PAUSE = Duration.ofSeconds(1);

    private final StatusToggleRegistry statusLine;
    private final StaffModeState staffModeState;
    private final StaffToolItems toolItems;
    private final FreezeRuntimeState freezeState;
    private final VanishService vanishService;
    private final SettingsService settings;
    private final MessageService messages;

    StaffModeTargetTracker(
            StaffModeState staffModeState, StaffToolItems toolItems, FreezeRuntimeState freezeState,
            VanishService vanishService, SettingsService settings, MessageService messages, StatusToggleRegistry statusLine) {
        this.statusLine = statusLine;
        this.staffModeState = staffModeState;
        this.toolItems = toolItems;
        this.freezeState = freezeState;
        this.vanishService = vanishService;
        this.settings = settings;
        this.messages = messages;
    }

    void tick() {
        for (Player player : Bukkit.getOnlinePlayers()) {
            // Dead players respawn with the tools they kept.
            if (staffModeState.isActive(player.getUniqueId()) && !player.isDead()) {
                // A timer has no language of its own: tools and actionbar in the staff member's.
                LocaleScope.run(messages.localeOf(player), () -> refresh(player));
            }
        }
    }

    private void refresh(Player player) {
        toolItems.restoreIfTampered(player);
        Player target = targetedPlayer(player);
        boolean frozen = target != null && freezeState.isFrozen(target.getUniqueId());
        boolean vanished = target != null && vanishService.isVanished(target.getUniqueId());
        StaffToolItems.Tool held = toolItems.toolOf(player.getInventory().getItemInMainHand()).orElse(null);
        toolItems.updateHeldTool(player, held, target, frozen, vanished);
        // In staff mode the action bar shows who is in sight, in place of the status line.
        statusLine.pauseStatusLine(player.getUniqueId(), STATUS_LINE_PAUSE);
        player.sendActionBar(actionbarFor(target));
    }

    private Component actionbarFor(Player target) {
        return target != null
                ? ComponentMessages.render(messages.get(MessageKey.of("moderation.gui.staffmode.actionbar.target"), target.getName()))
                : ComponentMessages.render(messages.get(MessageKey.of("moderation.gui.staffmode.actionbar.no-target")));
    }

    private Player targetedPlayer(Player staff) {
        return StaffModeTargeting.targetedPlayer(staff, settings.get(ModerationSettings.STAFFMODE_TARGET_RANGE_BLOCKS));
    }
}
