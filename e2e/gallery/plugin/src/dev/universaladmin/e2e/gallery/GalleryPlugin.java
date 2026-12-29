package dev.universaladmin.e2e.gallery;

import com.google.gson.Gson;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionValidator;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.UniversalAdminProvider;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.network.DefaultNetworkService;
import java.io.IOException;
import java.lang.reflect.Field;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.WorldCreator;
import org.bukkit.WorldType;
import org.bukkit.command.Command;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * Runs next to UniversalAdmin on the gallery's own server only (see {@code e2e/gallery/run.mjs}). It says which
 * {@code GuiPage} a player is looking at ({@code gallery page <player> <n>}) - titles alone do not tell - and
 * can turn a player into a mere visitor of the menus ({@code gallery visitor <player>}): whatever they click
 * leads to the next page, but no action is carried out, only reported. {@code gallery sql <file>} and
 * {@code gallery world <name>} help to fill the server. With E2E_GALLERY_NETWORK=<server name> in the
 * environment it shows the pages of network mode - without a second server and without MySQL.
 */
public final class GalleryPlugin extends JavaPlugin {

    private final Gson gson = new Gson();
    private UUID visitor;
    private boolean guarded;

    @Override
    public boolean onCommand(CommandSender sender, Command command, String label, String[] args) {
        try {
            switch (args[0]) {
                case "page" -> say("page", args[2], page(getServer().getPlayerExact(args[1])));
                case "visitor" -> {
                    Player player = getServer().getPlayerExact(args[1]);
                    visitor = player == null ? null : player.getUniqueId();
                    guard();
                    say("done", "visitor", args[1]);
                }
                case "sql" -> {
                    sql(Path.of(String.join(" ", java.util.Arrays.copyOfRange(args, 1, args.length))));
                    say("done", "sql", args[1]);
                }
                case "world" -> {
                    getServer().createWorld(new WorldCreator(args[1]).type(WorldType.FLAT).generateStructures(false));
                    say("done", "world", args[1]);
                }
                default -> say("unknown", args[0], null);
            }
        } catch (Exception | LinkageError e) {
            getLogger().log(Level.SEVERE, "gallery " + String.join(" ", args) + " failed", e);
        }
        return true;
    }

    private void say(String what, String which, Object data) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("say", what);
        line.put("of", which);
        line.put("data", data);
        getLogger().info(gson.toJson(line));
    }

    private static UniversalAdmin platform() {
        return UniversalAdminProvider.get();
    }

    // --- The open page ------------------------------------------------------

    private static Map<String, Object> page(Player player) throws ReflectiveOperationException {
        if (player == null) {
            return null;
        }
        GuiView view = GuiView.of(player.getOpenInventory().getTopInventory()).orElse(null);
        if (view == null) {
            return null;
        }
        Map<String, Object> page = new LinkedHashMap<>();
        page.put("id", view.pageId().toString());
        page.put("class", view.page().getClass().getName().replaceFirst("^.*\\.", ""));
        page.put("view", System.identityHashCode(view));
        page.put("live", view.page().live());
        page.put("editable", view.editable());
        page.put("buttons", new TreeSet<>(((Map<?, ?>) read(view, "buttons")).keySet()));
        return page;
    }

    private static Object read(Object from, String name) throws ReflectiveOperationException {
        Field field = from.getClass().getDeclaredField(name);
        field.setAccessible(true);
        return field.get(from);
    }

    private static void write(Object to, String name, Object value) throws ReflectiveOperationException {
        Field field = to.getClass().getDeclaredField(name);
        field.setAccessible(true);
        field.set(to, value);
    }

    // --- Looking without touching -------------------------------------------

    /** Every action refuses the visitor from now on, except the ones that only read what a page shows. */
    private void guard() {
        if (guarded) {
            return;
        }
        guarded = true;
        ActionRegistry actions = platform().actions();
        for (ActionDefinition<?, ?> definition : List.copyOf(actions.all())) {
            if (!onlyReads(definition.id())) {
                actions.unregister(definition.id());
                actions.register(guarded(definition));
            }
        }
        platform().actionExecutor().subscribe(event -> {
            if (event instanceof ActionEvent.Executing<?> executing && executing.context().source() == Source.GUI
                    && isVisitor(executing.context()) && !onlyReads(executing.id())) {
                say("action", executing.id().toString(), null);
            }
        });
    }

    private boolean isVisitor(ActionContext context) {
        return visitor != null && visitor.equals(context.actor().playerId());
    }

    private static boolean onlyReads(ActionId id) {
        String name = id.key().name();
        return name.endsWith(".view") || name.contains(".get-");
    }

    private <I, R> ActionDefinition<I, R> guarded(ActionDefinition<I, R> definition) {
        ActionValidator<I> validator = (context, input) -> isVisitor(context)
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.FEATURE_DISABLED, "Not in the gallery"))
                : definition.validator().validate(context, input);
        return new ActionDefinition<>(definition.action(), definition.permission(), validator, definition.targetExtractor(),
                definition.selfTargetPolicy(), definition.enabledCheck(), definition.module(), definition.audited(), false,
                definition.auditSummary(), definition.auditDetails(), definition.auditArgs());
    }

    // --- Something to look at -----------------------------------------------

    /** Runs a script: one statement per line, {@code --} starts a comment. */
    private static void sql(Path file) throws IOException, SQLException {
        try (Connection connection = platform().storage().dataSource().getConnection(); Statement statement = connection.createStatement()) {
            for (String line : Files.readAllLines(file)) {
                if (!line.isBlank() && !line.startsWith("--")) {
                    statement.execute(line);
                }
            }
        }
    }

    /**
     * Network mode as it looks with a proxy and a shared MySQL database, which this server does not have. The
     * plugin decides at startup whether it is on, from the kind of database; so it is switched on right after
     * that decision and before the modules - when the first of them is announced in the log.
     */
    @Override
    public void onLoad() {
        String name = System.getenv("E2E_GALLERY_NETWORK");
        if (name == null || name.isBlank()) {
            return;
        }
        Plugin plugin = getServer().getPluginManager().getPlugin("UniversalAdmin");
        Logger logger = plugin.getLogger();
        logger.setLevel(Level.FINE);
        logger.addHandler(new Handler() {
            @Override
            public void publish(LogRecord record) {
                if (record.getMessage() != null && record.getMessage().startsWith("Discovered module")) {
                    logger.removeHandler(this);
                    logger.setLevel(null);
                    try {
                        network((DefaultNetworkService) read(plugin, "network"), name);
                    } catch (ReflectiveOperationException e) {
                        getLogger().log(Level.SEVERE, "Network mode could not be switched on", e);
                    }
                }
            }

            @Override
            public void flush() {
            }

            @Override
            public void close() {
            }
        });
    }

    private static void network(DefaultNetworkService network, String name) throws ReflectiveOperationException {
        network.stop();
        write(network, "enabled", true);
        write(network, "serverName", name);
        write(network, "nameConfirmed", true);
        // What the proxy would say about a server without UniversalAdmin.
        write(network, "proxySnapshot", Map.of("minigames", List.of("Kevin_HD", "Marlon06", "xLunaticx")));
        network.start();
    }

    /**
     * The other servers of the network are rows in the database; without this all of them are down after 20 seconds.
     * One with a TPS of 0 is meant to be down, for three minutes now.
     */
    @Override
    public void onEnable() {
        getServer().getScheduler().runTaskTimerAsynchronously(this, () -> {
            try (Connection connection = platform().storage().dataSource().getConnection();
                    PreparedStatement alive = connection.prepareStatement(
                            "UPDATE ua_network_servers SET last_seen = CASE WHEN tps > 0 THEN ? ELSE ? END WHERE name <> ?")) {
                alive.setLong(1, System.currentTimeMillis());
                alive.setLong(2, System.currentTimeMillis() - 180_000L);
                alive.setString(3, String.valueOf(System.getenv("E2E_GALLERY_NETWORK")));
                alive.executeUpdate();
            } catch (SQLException e) {
                getLogger().warning("Keeping the other servers alive failed: " + e.getMessage());
            }
        }, 0L, 60L);
    }
}
