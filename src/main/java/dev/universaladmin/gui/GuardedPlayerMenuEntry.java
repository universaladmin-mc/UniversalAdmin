package dev.universaladmin.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.PermissionNode;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.entity.Player;

/**
 * A {@link PlayerMenuEntry} as the pages of the core see it: one that throws
 * is left out or grey, and everything else about the player is drawn as usual.
 */
public final class GuardedPlayerMenuEntry implements PlayerMenuEntry {

    /** For an entry that does not even say who may see it; {@link #visible} hides it from everybody. */
    private static final PermissionNode NOBODY = PermissionNode.core("nobody");

    private final PlayerMenuEntry entry;
    private final String id;
    private final String name;
    private final Contributed contributed;

    public GuardedPlayerMenuEntry(PlayerMenuEntry entry, MessageService messages, Logger logger) {
        this.entry = entry;
        this.id = entry.id();
        this.name = "Profile button " + id;
        this.contributed = new Contributed(messages, logger);
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public int order() {
        return contributed.ask(name, entry::order, () -> PlayerMenuEntry.super.order());
    }

    @Override
    public PlayerMenuGroup group() {
        return contributed.ask(name, entry::group, () -> PlayerMenuGroup.MORE);
    }

    @Override
    public PermissionNode permission() {
        return contributed.ask(name, entry::permission, () -> NOBODY);
    }

    @Override
    public boolean requiresOnline() {
        return contributed.ask(name, entry::requiresOnline, () -> true);
    }

    @Override
    public boolean visible(Player viewer, PlayerRef target) {
        return permission() != NOBODY && contributed.ask(name, () -> entry.visible(viewer, target), () -> false);
    }

    @Override
    public Optional<ActionId> action(PlayerRef target) {
        return contributed.ask(name, () -> entry.action(target), Optional::empty);
    }

    @Override
    public GuiButton button(Player viewer, PlayerRef target) {
        return contributed.ask(name, () -> {
            GuiButton button = entry.button(viewer, target);
            Objects.requireNonNull(button.item(), "no icon");
            return button.around(click -> contributed.click(name, click));
        }, () -> new GuiButton(contributed.broken(), permission(), click -> {
        }));
    }

    @Override
    public GuiItem icon(Player viewer, PlayerRef target) {
        return contributed.ask(name, () -> Objects.requireNonNull(entry.icon(viewer, target), "no icon"), contributed::broken);
    }

    @Override
    public CompletableFuture<Supplier<GuiItem>> detailedIcon(Player viewer, PlayerRef target) {
        return contributed.ask(name, () -> {
            CompletableFuture<Supplier<GuiItem>> lookup = entry.detailedIcon(viewer, target);
            return lookup == null ? null : lookup.thenApply(icon -> () ->
                    contributed.ask(name, () -> Objects.requireNonNull(icon.get(), "no icon"), () -> icon(viewer, target)));
        }, () -> null);
    }

    @Override
    public void onClick(GuiClickContext context, PlayerRef target) {
        contributed.click(name, click -> entry.onClick(click, target)).handle(context);
    }
}
