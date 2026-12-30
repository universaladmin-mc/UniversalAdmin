package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.player.Whereabouts;
import io.papermc.paper.datacomponent.DataComponentTypes;
import io.papermc.paper.datacomponent.item.ResolvableProfile;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.inventory.ItemStack;

/**
 * A purely visual slot in a {@link GuiView} - no click behavior. Use
 * {@link GuiButton} instead for anything the viewer can interact with.
 * Immutable: building one never touches an already-open inventory.
 *
 * <p>What {@link #of} and {@link #playerHead} make are icons: since 2.5 their
 * tooltip has only the given name and lore, none of the game's own lines. To
 * show a real item with everything it says, use the constructor.
 */
public record GuiItem(ItemStack itemStack) {

    public GuiItem {
        itemStack = itemStack.clone();
    }

    public static GuiItem of(Material material, Component name) {
        return of(material, name, List.of());
    }

    public static GuiItem of(Material material, Component name, List<Component> lore) {
        ItemStack stack = new ItemStack(material);
        stack.editMeta(meta -> {
            meta.displayName(name(name));
            if (!lore.isEmpty()) {
                meta.lore(GuiLore.fit(lore).stream().map(GuiItem::loreLine).toList());
            }
        });
        return new GuiItem(IconTooltip.clean(stack));
    }

    /**
     * A pane of {@code glass} without a name and without a tooltip - the
     * frame, dividers and unused space of a menu (ADR 0027).
     *
     * @since 1.7
     */
    public static GuiItem pane(GuiGlass glass) {
        ItemStack stack = new ItemStack(material(glass));
        stack.editMeta(meta -> meta.setHideTooltip(true));
        return new GuiItem(stack);
    }

    /**
     * A named pane of {@code glass} - a state (on/off), a group label or a
     * tab, where the colour itself carries the meaning.
     *
     * @since 1.7
     */
    public static GuiItem glass(GuiGlass glass, Component name, List<Component> lore) {
        return of(material(glass), name, lore);
    }

    private static Material material(GuiGlass glass) {
        Material material = Material.matchMaterial(glass.paneKey());
        return material != null ? material : Material.BLACK_STAINED_GLASS_PANE;
    }

    /**
     * This item greyed out: a grey pane with the same name and, instead of
     * the description, {@code reason}. See {@link GuiButton#against} and
     * {@link GuiButton#unavailable}.
     *
     * @since 2.3
     */
    public GuiItem unavailable(Component reason) {
        Component name = itemStack.getItemMeta() == null ? null : itemStack.getItemMeta().displayName();
        String plain = name == null ? "" : PlainTextComponentSerializer.plainText().serialize(name);
        return glass(GuiGlass.GRAY, Component.text(plain, NamedTextColor.GRAY), List.of(reason));
    }

    /** An unnamed filler item - decorative border/spacer slots. */
    public static GuiItem filler(Material material) {
        return of(material, Component.empty());
    }

    /**
     * A {@code PLAYER_HEAD} showing {@code player}'s real skin, not the
     * generic Steve texture a bare {@code GuiItem.of(Material.PLAYER_HEAD, ...)}
     * would render. Works for both online and offline players - the client
     * resolves the skin from {@code player}'s cached profile either way, the
     * same as a vanilla player-head item obtained in survival.
     *
     * <p>Set as a component, not with {@code SkullMeta#setOwningPlayer}: if
     * the skin is not known here - an offline player, or anybody on a server
     * in offline mode - the server would ask Mojang for it every time the
     * item is built, which in an open menu is once a second, and never use
     * the answer. Editing the meta of the finished head asks again, so the
     * owner comes last.
     */
    public static GuiItem playerHead(OfflinePlayer player, Component name, List<Component> lore) {
        if (!(player instanceof Player online)) {
            return ownHead(player.getUniqueId(), name, lore);
        }
        ItemStack stack = of(Material.PLAYER_HEAD, name, lore).itemStack();
        stack.setData(DataComponentTypes.PROFILE, ResolvableProfile.resolvableProfile(online.getPlayerProfile()));
        return new GuiItem(stack);
    }

    /**
     * The head that belongs to {@code player}'s name: somebody nicked wears
     * another skin, and beside their real name - in a list of punishments, say -
     * it would tell who is behind the nick.
     *
     * @since 2.5
     * @deprecated does not know who looks at it, so it gives away who is
     *     vanished and whoever left under a nick; see
     *     {@link #playerHead(Player, PlayerRef, Component, List)}
     */
    @Deprecated(since = "2.6")
    public static GuiItem playerHead(PlayerRef player, Component name, List<Component> lore) {
        return PlayerNames.isBehindNick(player) ? ownHead(player.id(), name, lore)
                : playerHead(Bukkit.getOfflinePlayer(player.id()), name, lore);
    }

    private static GuiItem ownHead(UUID playerId, Component name, List<Component> lore) {
        ItemStack stack = of(Material.PLAYER_HEAD, name, lore).itemStack();
        stack.setData(DataComponentTypes.PROFILE, ResolvableProfile.resolvableProfile().uuid(playerId).build());
        return new GuiItem(stack);
    }

    /**
     * This item with the glint of an enchanted one, or without it - what is
     * switched on or selected right now.
     *
     * @since 2.5
     */
    public GuiItem glint(boolean glint) {
        ItemStack stack = itemStack.clone();
        // Not through the meta: on a head that would look the skin up again, see #playerHead.
        stack.setData(DataComponentTypes.ENCHANTMENT_GLINT_OVERRIDE, glint);
        return new GuiItem(stack);
    }

    /**
     * This item as a stack of {@code amount} - a number that can be read
     * without pointing at it. Kept between 1 and the most the item stacks to.
     *
     * @since 2.5
     */
    public GuiItem amount(int amount) {
        ItemStack stack = itemStack.clone();
        stack.setAmount(Math.max(1, Math.min(stack.getMaxStackSize(), amount)));
        return new GuiItem(stack);
    }

    /**
     * The head of a player {@code viewer} reads about under the name
     * {@code shown}. Like {@link #playerHead(OfflinePlayer, Component, List)},
     * but it does not give away more than the name does: a player's profile
     * names a nick, so somebody who may not know that they are here gets the
     * head of an offline player, and one who left under a nick has no skin.
     *
     * @param shown the player with the name the viewer reads, see {@link PlayerNames#shownTo(CommandSender, UUID, String)}
     * @since 2.6
     */
    public static GuiItem playerHead(Player viewer, PlayerRef shown, Component name, List<Component> lore) {
        Optional<Player> here = Whereabouts.here(viewer, shown);
        if (here.isPresent()) {
            return playerHead(here.get(), name, lore);
        }
        return PlayerNames.isNickTo(viewer, shown) ? of(Material.PLAYER_HEAD, name, lore) : ownHead(shown.id(), name, lore);
    }

    // Vanilla renders custom names and lore italic, lore in dark purple and
    // some names in their item's rarity colour (yellow, aqua). Plain menu text
    // should never inherit any of that: names default to white, lore to
    // gray, neither italic - text that sets its own colour keeps it.
    private static Component name(Component component) {
        return component.decoration(TextDecoration.ITALIC, false).colorIfAbsent(NamedTextColor.WHITE);
    }

    private static Component loreLine(Component component) {
        return component.decoration(TextDecoration.ITALIC, false).colorIfAbsent(NamedTextColor.GRAY);
    }
}
