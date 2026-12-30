package dev.universaladmin.e2e;

import io.papermc.paper.inventory.tooltip.TooltipContext;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerLoginEvent;
import org.bukkit.inventory.ItemStack;
import org.bukkit.permissions.Permission;
import org.bukkit.permissions.PermissionAttachment;
import org.bukkit.permissions.PermissionDefault;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Runs next to UniversalAdmin on the test servers only. It stands in for a permission plugin
 * ({@code e2e permission <player> <node> <true|false>}), prints a marker that tells the tests that the
 * output of a console command is complete ({@code e2e mark <text>}), and ends the server when the test
 * process is gone - so a killed test run never leaves a server behind.
 *
 * <p>It also tells what the game writes into a tooltip below the text of a menu, as the client would show it:
 * {@code e2e tooltips <player>} for the menu a player has open, {@code e2e icons} for every item there is, made
 * into an icon by the plugin.
 *
 * <p>{@code e2e broken <visible|icon|click>} is an extension whose button on every profile throws there, as it does
 * once a plugin it needs is disabled; {@code e2e broken <visible|icon|click> off} takes the button away.
 *
 * <p>{@code e2e extensions <count>} stands in for that many extensions, each with a page in the main menu ("Extra 1")
 * and a setting of its own. They stay until the server is restarted.
 *
 * <p>{@code e2e knows <node> ...} registers permissions, as an extension does that brings them; {@code e2e may <player>
 * <node>} says whether somebody has one.
 */
public final class HelperPlugin extends JavaPlugin implements Listener {

    private final Map<String, Map<String, Boolean>> permissions = new LinkedHashMap<>();
    private final Map<String, PermissionAttachment> attachments = new LinkedHashMap<>();

    @Override
    public void onLoad() {
        Long runner = Long.getLong("e2e.runner");
        if (runner != null) {
            ProcessHandle.of(runner).ifPresentOrElse(
                    process -> process.onExit().thenRun(() -> Runtime.getRuntime().halt(1)),
                    () -> Runtime.getRuntime().halt(1));
        }
    }

    @Override
    public void onEnable() {
        getServer().getPluginManager().registerEvents(this, this);
    }

    /** As early as permission plugins do it: whether somebody may join can depend on a permission. */
    @SuppressWarnings("deprecation")
    @EventHandler(priority = EventPriority.LOWEST)
    public void onLogin(PlayerLoginEvent event) {
        attachments.remove(event.getPlayer().getName());
        apply(event.getPlayer());
    }

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        if (args.length == 2 && args[0].equals("mark")) {
            getLogger().info("mark " + args[1]);
            return true;
        }
        if (args.length == 4 && args[0].equals("permission")) {
            permissions.computeIfAbsent(args[1], ignored -> new LinkedHashMap<>()).put(args[2], Boolean.valueOf(args[3]));
            Player player = getServer().getPlayerExact(args[1]);
            if (player != null) {
                apply(player);
                player.updateCommands();
            }
            return true;
        }
        if (args.length >= 2 && args[0].equals("knows")) {
            List.of(args).subList(1, args.length).forEach(
                    node -> getServer().getPluginManager().addPermission(new Permission(node, PermissionDefault.OP)));
            return true;
        }
        if (args.length == 3 && args[0].equals("may")) {
            sender.sendMessage(args[1] + " " + args[2] + ": " + getServer().getPlayerExact(args[1]).hasPermission(args[2]));
            return true;
        }
        if (args.length == 2 && args[0].equals("tooltips")) {
            Player player = getServer().getPlayerExact(args[1]);
            for (ItemStack item : player.getOpenInventory().getTopInventory().getContents()) {
                // A real item in an inventory editor has no name of ours.
                if (item != null && item.hasItemMeta() && item.getItemMeta().hasDisplayName() && !item.getItemMeta().isHideTooltip()) {
                    addedByTheGame(item, player).ifPresent(sender::sendMessage);
                }
            }
            return true;
        }
        if (args.length == 1 && args[0].equals("icons")) {
            try {
                Class<?> icons = getServer().getPluginManager().getPlugin("UniversalAdmin").getClass().getClassLoader()
                        .loadClass("dev.universaladmin.gui.GuiItem");
                for (Material material : Material.values()) {
                    if (!material.isLegacy() && material.isItem() && !material.isAir()) {
                        Object icon = icons.getMethod("of", Material.class, Component.class, List.class)
                                .invoke(null, material, Component.text("Name"), List.of(Component.text("Lore")));
                        addedByTheGame((ItemStack) icons.getMethod("itemStack").invoke(icon), null).ifPresent(sender::sendMessage);
                    }
                }
            } catch (ReflectiveOperationException e) {
                sender.sendMessage(e.toString());
            }
            return true;
        }
        if (args.length >= 2 && args[0].equals("broken")) {
            try {
                broken(args[1], args.length == 2);
            } catch (ReflectiveOperationException e) {
                sender.sendMessage(e.toString());
            }
            return true;
        }
        if (args.length == 2 && args[0].equals("extensions")) {
            try {
                for (int number = 1; number <= Integer.parseInt(args[1]); number++) {
                    extension("extra" + number, "Extra " + number);
                }
            } catch (ReflectiveOperationException e) {
                sender.sendMessage(e.toString());
            }
            return true;
        }
        return false;
    }

    private void extension(String id, String name) throws ReflectiveOperationException {
        ClassLoader loader = getServer().getPluginManager().getPlugin("UniversalAdmin").getClass().getClassLoader();
        Object plugin = loader.loadClass("dev.universaladmin.core.UniversalAdminProvider").getMethod("get").invoke(null);
        Class<?> api = loader.loadClass("dev.universaladmin.core.UniversalAdmin");
        Class<?> moduleId = loader.loadClass("dev.universaladmin.module.ModuleId");
        Class<?> pageId = loader.loadClass("dev.universaladmin.gui.GuiPageId");
        Class<?> permission = loader.loadClass("dev.universaladmin.permission.PermissionNode");
        Class<?> builders = loader.loadClass("dev.universaladmin.module.ModuleDescriptor$Builder");
        Object key = moduleId.getMethod("of", String.class, String.class).invoke(null, id, id);
        Object builder = loader.loadClass("dev.universaladmin.module.ModuleDescriptor").getMethod("builder", moduleId, String.class)
                .invoke(null, key, name);
        // The page behind the button is not what matters: the help for the team is there on every server.
        builders.getMethod("menu", pageId, permission).invoke(builder, pageId.getMethod("core", String.class).invoke(null, "team.help"),
                permission.getMethod("core", String.class).invoke(null, "menu.open"));
        Class<?> groups = loader.loadClass("dev.universaladmin.module.MenuGroup");
        builders.getMethod("menuGroup", groups).invoke(builder, groups.getField("PLAYERS").get(null));
        Object descriptor = builders.getMethod("build").invoke(builder);

        Class<?> modules = loader.loadClass("dev.universaladmin.module.Module");
        Object module = Proxy.newProxyInstance(loader, new Class<?>[] {modules},
                (proxy, method, values) -> method.getName().equals("descriptor") ? descriptor : null);
        Object registry = api.getMethod("moduleRegistry").invoke(plugin);
        registry.getClass().getMethod("register", modules).invoke(registry, module);
        Class<?> states = loader.loadClass("dev.universaladmin.module.ModuleState");
        Method transition = registry.getClass().getDeclaredMethod("transition", moduleId, states);
        transition.setAccessible(true);
        transition.invoke(registry, key, states.getField("ENABLED").get(null));

        Class<?> keys = loader.loadClass("dev.universaladmin.settings.SettingKey");
        Class<?> types = loader.loadClass("dev.universaladmin.settings.SettingType");
        Class<?> definitions = loader.loadClass("dev.universaladmin.settings.SettingDefinition");
        Object setting = definitions.getMethod("builder", keys, types, Object.class).invoke(null,
                keys.getMethod("of", String.class, String.class).invoke(null, id, id + ".enabled"),
                loader.loadClass("dev.universaladmin.settings.SettingTypes").getField("BOOLEAN").get(null), Boolean.TRUE);
        Object settings = api.getMethod("settingRegistry").invoke(plugin);
        settings.getClass().getMethod("register", definitions).invoke(settings, setting.getClass().getMethod("build").invoke(setting));
    }

    private void broken(String part, boolean on) throws ReflectiveOperationException {
        ClassLoader loader = getServer().getPluginManager().getPlugin("UniversalAdmin").getClass().getClassLoader();
        Class<?> entries = loader.loadClass("dev.universaladmin.gui.PlayerMenuEntry");
        Class<?> items = loader.loadClass("dev.universaladmin.gui.GuiItem");
        Class<?> api = loader.loadClass("dev.universaladmin.core.UniversalAdmin");
        Object plugin = loader.loadClass("dev.universaladmin.core.UniversalAdminProvider").getMethod("get").invoke(null);
        Object registry = api.getMethod("playerMenu").invoke(plugin);
        String id = "e2e:broken-" + part;
        if (!on) {
            registry.getClass().getMethod("unregister", String.class).invoke(registry, id);
            return;
        }
        Object entry = Proxy.newProxyInstance(loader, new Class<?>[] {entries}, (proxy, method, values) -> {
            if (method.getName().equals(part) || method.getName().equals("onClick")) {
                throw new NoClassDefFoundError("gone/" + part);
            }
            return switch (method.getName()) {
                case "id" -> id;
                case "permission" -> null;
                case "icon" -> items.getMethod("of", Material.class, Component.class)
                        .invoke(null, Material.STONE, Component.text("Broken " + part));
                default -> InvocationHandler.invokeDefault(proxy, method, values);
            };
        });
        registry.getClass().getMethod("register", entries).invoke(registry, entry);
    }

    private static Optional<String> addedByTheGame(ItemStack item, Player viewer) {
        List<Component> lines = item.computeTooltipLines(TooltipContext.create(false, false), viewer);
        int ours = 1 + (item.getItemMeta().hasLore() ? item.getItemMeta().lore().size() : 0);
        return lines.size() <= ours ? Optional.empty() : Optional.of(item.getType().name() + ": "
                + lines.stream().map(PlainTextComponentSerializer.plainText()::serialize).collect(Collectors.joining(" | ")));
    }

    private void apply(Player player) {
        PermissionAttachment attachment = attachments.computeIfAbsent(player.getName(), ignored -> player.addAttachment(this));
        permissions.getOrDefault(player.getName(), Map.of()).forEach(attachment::setPermission);
    }
}
