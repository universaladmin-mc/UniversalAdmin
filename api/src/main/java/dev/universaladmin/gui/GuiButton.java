package dev.universaladmin.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.BiFunction;
import java.util.function.UnaryOperator;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * A clickable {@link GuiView} slot: an icon plus a click handler, and
 * optionally a {@link PermissionNode} the viewer must hold.
 *
 * <p><b>Permission is display-only.</b> {@link GuiView#place(int, GuiButton, org.bukkit.entity.Player)}
 * refuses to place a button the viewer lacks permission for - the slot is
 * left empty rather than shown disabled, so there is nothing to click in
 * the first place. {@link #handle} re-checks anyway, for a page that was
 * drawn before the viewer lost the permission; it is not the
 * real authorization. The {@link dev.universaladmin.action.Action}/service
 * this button ultimately calls into must authorize again on its own - see
 * docs/architecture/decisions/0004-gui-service-separation.md and the
 * "Permissions" section of docs/development/gui-framework.md.
 *
 * <p>A button that does something to a player says so with {@link #against}.
 * If an {@link dev.universaladmin.action.ActionGuard} would refuse the viewer
 * that - the player has a higher rank -, it is shown greyed out, with the
 * reason instead of a click.
 */
public final class GuiButton {

    private final GuiItem item;
    private final PermissionNode permission;
    private final ClickHandler onClick;
    /** What the guards are asked before the button is shown. */
    private final List<BiFunction<GuiObjections, Player, Optional<Component>>> questions;

    public GuiButton(GuiItem item, PermissionNode permission, ClickHandler onClick) {
        this(item, permission, onClick, List.of());
    }

    private GuiButton(GuiItem item, PermissionNode permission, ClickHandler onClick,
            List<BiFunction<GuiObjections, Player, Optional<Component>>> questions) {
        this.item = item;
        this.permission = permission;
        this.onClick = onClick;
        this.questions = questions;
    }

    /**
     * An item that only shows something - a value, a status - placed like a
     * button, e.g. among the entries of a {@link GuiRows} row. A click does
     * nothing.
     *
     * @since 1.8
     */
    public static GuiButton display(GuiItem item) {
        return new GuiButton(item, null, context -> {
        });
    }

    /** A button anyone who can see the page may click. */
    public static GuiButton of(GuiItem item, ClickHandler onClick) {
        return new GuiButton(item, null, onClick);
    }

    /**
     * This button, as one that leads to {@code action} being done to
     * {@code player}: greyed out for a viewer who would be refused that.
     *
     * @since 2.3
     */
    public GuiButton against(ActionId action, ActionTarget player) {
        return asking((objections, viewer) -> objections.against(viewer, action, player));
    }

    /**
     * This button, as one that undoes with {@code action} what
     * {@code issuer} did: greyed out for a viewer who would be refused that.
     *
     * @since 2.3
     */
    public GuiButton undoing(ActionId action, ActionTarget issuer) {
        return asking((objections, viewer) -> objections.undoing(viewer, action, issuer));
    }

    private GuiButton asking(BiFunction<GuiObjections, Player, Optional<Component>> question) {
        List<BiFunction<GuiObjections, Player, Optional<Component>>> all = new ArrayList<>(questions);
        all.add(question);
        return new GuiButton(item, permission, onClick, List.copyOf(all));
    }

    /** Why {@code viewer} cannot use this button, empty if they can. */
    Optional<Component> objection(GuiObjections objections, Player viewer) {
        return questions.stream().map(question -> question.apply(objections, viewer)).flatMap(Optional::stream).findFirst();
    }

    public GuiItem item() {
        return item;
    }

    public Optional<PermissionNode> permission() {
        return Optional.ofNullable(permission);
    }

    /** {@code true} if this button has no permission requirement, or {@code viewer} holds it. */
    public boolean isVisibleTo(Player viewer) {
        return permission == null || viewer.hasPermission(permission.value());
    }

    void handle(GuiClickContext context) {
        AbstractGuiPage page = context.page() instanceof AbstractGuiPage drawn ? drawn : null;
        if (page != null && page.refused(context.viewer())) {
            return;
        }
        if (!isVisibleTo(context.viewer())) {
            if (page != null) {
                page.buttonRefused(context.viewer());
            }
            return;
        }
        onClick.handle(context);
    }

    /**
     * This button while it cannot work - the player is offline, nothing is
     * running: it keeps its place, grey, and says why instead of doing
     * nothing. Whoever lacks its permission still does not see it.
     *
     * @since 2.5
     */
    public GuiButton unavailable(net.kyori.adventure.text.Component reason) {
        return new GuiButton(item.unavailable(reason), permission, context -> {
        });
    }

    /**
     * This button with another icon - the same permission, the same click.
     * For one whose name gets a number once it is loaded.
     *
     * @since 2.5
     */
    public GuiButton withItem(GuiItem item) {
        return new GuiButton(item, permission, onClick, questions);
    }

    /** This button with {@code around} its click handler in place of the handler. */
    GuiButton around(UnaryOperator<ClickHandler> around) {
        return new GuiButton(item, permission, around.apply(onClick), questions);
    }

    @FunctionalInterface
    public interface ClickHandler {
        void handle(GuiClickContext context);
    }
}
