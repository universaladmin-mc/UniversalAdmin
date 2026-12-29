package dev.universaladmin.notification;

import java.util.List;
import org.bukkit.entity.Player;

/**
 * The one place that decides who gets which alert: whoever has the
 * permission of the {@link AlertKind} and has not switched it off for
 * themselves. {@link NotificationService#notifyStaff(AlertKind, Notification)}
 * asks it; ask it yourself where a text is not the same for everybody, or for
 * one player who has just joined.
 *
 * <p>Answers from memory. Main thread, like every question for a permission.
 *
 * @since 2.5
 */
public interface StaffAlerts {

    /**
     * Gives {@code kind} a switch. Prefer
     * {@link dev.universaladmin.module.ModuleContext#registerAlert}, which
     * takes it away again with the module.
     *
     * @throws IllegalArgumentException if there is another kind with its id
     */
    void register(AlertKind kind);

    void unregister(AlertKind kind);

    /** Every registered kind - UniversalAdmin's own first, then in the order they came. */
    List<AlertKind> kinds();

    /** Whether {@code player} is to be told: also {@code true} for a kind nobody registered, if they have its permission. */
    boolean wants(Player player, AlertKind kind);

    /** Everybody online here who {@linkplain #wants wants} it. */
    List<Player> receivers(AlertKind kind);
}
