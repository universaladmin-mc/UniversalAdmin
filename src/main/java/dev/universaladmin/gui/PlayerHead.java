package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The head of the player a page is about: "Alina_B - muted, 2d 6h left",
 * glinting while something is in force against them. What is in force comes
 * from {@link PlayerRecord} and is there a moment after the name.
 */
public final class PlayerHead {

    private final ServiceRegistry services;
    private final TaskScheduler scheduler;

    public PlayerHead(ServiceRegistry services, TaskScheduler scheduler) {
        this.services = services;
        this.scheduler = scheduler;
    }

    /**
     * @param online  a skull stands for somebody who is not
     * @param first   lines above what is in force
     * @param last    lines below it
     * @param onClick {@code null} if a click does nothing
     */
    public void place(GuiView view, int slot, Player viewer, PlayerRef player, boolean online,
            List<Component> first, List<Component> last, GuiButton.ClickHandler onClick) {
        Component name = Component.text(player.name(), NamedTextColor.GOLD);
        draw(view, slot, viewer, item(player, online, name, lines(first, List.of(), last)), onClick);
        services.get(PlayerRecord.class).filter(record -> record.visibleTo(viewer)).ifPresent(record -> {
            String locale = LocaleScope.current();
            record.of(player.id()).thenAccept(found -> scheduler.runOnMainThread(() -> LocaleScope.run(locale, () -> {
                if (view.isOpenFor(viewer)) {
                    PlayerRecord.Standing standing = found.get();
                    Component state = Component.join(JoinConfiguration.noSeparators(), name, Component.text(" - ", NamedTextColor.GRAY), standing.text());
                    draw(view, slot, viewer, item(player, online, state, lines(first, standing.lines(), last)).glint(standing.inForce()), onClick);
                }
            })));
        });
    }

    private static void draw(GuiView view, int slot, Player viewer, GuiItem item, GuiButton.ClickHandler onClick) {
        if (onClick == null) {
            view.place(slot, item);
        } else {
            view.place(slot, GuiButton.of(item, onClick), viewer);
        }
    }

    private static GuiItem item(PlayerRef player, boolean online, Component name, List<Component> lore) {
        return online ? GuiItem.playerHead(Bukkit.getOfflinePlayer(player.id()), name, lore) : GuiItem.of(Material.SKELETON_SKULL, name, lore);
    }

    private static List<Component> lines(List<Component> first, List<Component> inForce, List<Component> last) {
        List<Component> lines = new ArrayList<>(first);
        lines.addAll(inForce);
        lines.addAll(last);
        return lines;
    }
}
