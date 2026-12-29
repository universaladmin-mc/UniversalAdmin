package dev.universaladmin.modules.network.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkServer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * The actions of the Network module: go to a player or server, bring a
 * player here, send a player to a server, and alert every server. All of
 * them only start the move - the proxy carries it out a moment later - and
 * all of them are audited like any other action.
 */
public final class NetworkActions {

    public static final ActionId GOTO = ActionId.core("network.goto");
    public static final ActionId BRING = ActionId.core("network.bring");
    public static final ActionId SEND = ActionId.core("network.send");
    public static final ActionId CONNECT = ActionId.core("network.connect");
    public static final ActionId ALERT = ActionId.core("network.alert");

    /** The channel alerts travel on. */
    public static final String ALERT_TOPIC = "network.alert";

    /** @param playerName who to move; {@code server} where to */
    public record SendInput(String playerName, String server) {
    }

    private NetworkActions() {
    }

    /** The acting staff member, online on this server - every move except {@link Send} needs one. */
    private static Optional<Player> actor(ActionContext context) {
        return context.actor().playerId() == null ? Optional.empty() : Optional.ofNullable(Bukkit.getPlayer(context.actor().playerId()));
    }

    private static <R> ActionResult<R> playerOnly() {
        return ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only"));
    }

    /**
     * Where the player is now, as the actor may know them - someone vanished is not in the network for staff who cannot see
     * vanished players. Without the database it is where they were last: the proxy moves players all the same.
     */
    private static CompletableFuture<Optional<NetworkPlayer>> find(
            NetworkService network, TaskScheduler scheduler, ActionContext context, String name) {
        return network.locate(name).exceptionally(error -> network.player(name))
                // Here a nicked player is found by the real name, too. Asking for nobody takes as long as for somebody who is offline.
                .thenCompose(found -> found.filter(player -> hidden(context, player, name)).isEmpty() ? CompletableFuture.completedFuture(found)
                        : network.locate("-").handle((nobody, error) -> Optional.<NetworkPlayer>empty()))
                .thenCompose(found -> scheduler.supplyOnMainThread(() -> found.filter(player -> player.id() == null
                        || player.id().equals(context.actor().playerId()) || !network.vanished(player.id())
                        || context.actor().hasPermission(NetworkVisibility.SEE_VANISHED))));
    }

    private static boolean hidden(ActionContext context, NetworkPlayer player, String typed) {
        return player.id() != null && PlayerNames.isBehindNick(context.actor(), new PlayerRef(player.id(), typed));
    }

    /** The guards were asked before the action, when nobody may have known yet whose name it is: somebody who just joined under a nick. */
    private static <R> Optional<ActionResult.Failure<R>> objection(
            ActionExecutor executor, ActionContext context, ActionId action, NetworkPlayer player) {
        return player.id() == null ? Optional.empty() : executor.objection(context, action, ActionTarget.player(player.id(), player.name()));
    }

    private static Optional<NetworkServer> server(NetworkService network, String name) {
        return network.servers().stream().filter(candidate -> candidate.name().equalsIgnoreCase(name)).findFirst();
    }

    /** The proxy only knows real names - the network lists a nicked player under their nick. */
    private static CompletableFuture<NetworkPlayer> asTheProxyKnows(NetworkPlayer player, ServiceRegistry services) {
        if (player.id() == null) {
            return CompletableFuture.completedFuture(player);
        }
        String real = PlayerNames.real(player.id(), player.name());
        if (!real.equals(player.name())) {
            return CompletableFuture.completedFuture(named(player, real));
        }
        return services.get(PlayerDirectory.class)
                .map(directory -> directory.findById(player.id())
                        .handle((known, error) -> error != null || known.isEmpty() ? player : named(player, known.get().name())))
                .orElseGet(() -> CompletableFuture.completedFuture(player));
    }

    private static NetworkPlayer named(NetworkPlayer player, String name) {
        return new NetworkPlayer(player.id(), name, player.server(), player.since());
    }

    private static <R> ActionResult<R> unknownServer(String name) {
        return ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("network.action.unknown-server"), name);
    }

    private static <R> ActionResult<R> serverOffline(String name) {
        return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("network.action.server-offline"), name);
    }

    private static <R> ActionResult<R> notInNetwork(String name) {
        return ActionResult.failure(FailureReason.NOT_FOUND, MessageKey.of("network.action.player-not-found"), name);
    }

    private static <R> ActionResult<R> noProxy() {
        return ActionResult.failure(FailureReason.CONFLICT, MessageKey.of("network.action.no-proxy"));
    }

    /** Takes the staff member to a player, wherever in the network they are. Input: the player's name. */
    public static final class Goto implements Action<String, NetworkPlayer> {

        private final NetworkService network;
        private final TaskScheduler scheduler;

        public Goto(NetworkService network, TaskScheduler scheduler) {
            this.network = network;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return GOTO;
        }

        @Override
        public CompletableFuture<ActionResult<NetworkPlayer>> execute(ActionContext context, String name) {
            return scheduler.supplyOnMainThread(() -> actor(context)).thenCompose(staff -> {
                if (staff.isEmpty()) {
                    return CompletableFuture.completedFuture(playerOnly());
                }
                return find(network, scheduler, context, name).thenCompose(target -> target.isEmpty()
                        ? CompletableFuture.completedFuture(notInNetwork(name))
                        : go(staff.get(), target.get()));
            });
        }

        private CompletableFuture<ActionResult<NetworkPlayer>> go(Player staff, NetworkPlayer player) {
            if (player.id() == null) {
                // A server without UniversalAdmin: the proxy can take us
                // there, but nobody there can place us next to them.
                return network.connect(staff, player.server()).thenApply(moved -> moved
                        ? ActionResult.success(player, MessageKey.of("network.result.goto-server-only"), player.name(), player.server())
                        : noProxy());
            }
            boolean here = player.server().equalsIgnoreCase(network.serverName());
            return network.sendTo(staff, player.server(), new NetworkService.ArrivalTarget.ToPlayer(player.id()))
                    .thenApply(moved -> moved
                            ? ActionResult.success(player, MessageKey.of(here ? "network.result.goto-here" : "network.result.goto"),
                                    player.name(), player.server())
                            : noProxy());
        }
    }

    /** Brings a player from anywhere in the network to the staff member. Input: the player's name. */
    public static final class Bring implements Action<String, NetworkPlayer> {

        private final NetworkService network;
        private final TaskScheduler scheduler;
        private final ServiceRegistry services;
        private final ActionExecutor executor;

        public Bring(NetworkService network, TaskScheduler scheduler, ServiceRegistry services, ActionExecutor executor) {
            this.network = network;
            this.scheduler = scheduler;
            this.services = services;
            this.executor = executor;
        }

        @Override
        public ActionId id() {
            return BRING;
        }

        @Override
        public CompletableFuture<ActionResult<NetworkPlayer>> execute(ActionContext context, String name) {
            return scheduler.supplyOnMainThread(() -> actor(context)).thenCompose(staff -> {
                if (staff.isEmpty()) {
                    return CompletableFuture.completedFuture(playerOnly());
                }
                return find(network, scheduler, context, name).thenCompose(target -> {
                    if (target.isEmpty()) {
                        return CompletableFuture.completedFuture(notInNetwork(name));
                    }
                    return NetworkActions.<NetworkPlayer>objection(executor, context, BRING, target.get())
                            .<CompletableFuture<ActionResult<NetworkPlayer>>>map(CompletableFuture::completedFuture)
                            .orElseGet(() -> bring(staff.get(), target.get(), name));
                });
            });
        }

        private CompletableFuture<ActionResult<NetworkPlayer>> bring(Player staff, NetworkPlayer player, String name) {
            if (player.id() != null && player.server().equalsIgnoreCase(network.serverName())) {
                return network.bring(staff, player).thenApply(moved -> moved
                        ? ActionResult.success(player, MessageKey.of("network.result.bring-here"), player.name())
                        : notInNetwork(name));
            }
            return asTheProxyKnows(player, services).thenCompose(known -> network.bring(staff, known)).thenApply(moved -> moved
                    ? ActionResult.success(player, MessageKey.of("network.result.bring"), player.name(), player.server())
                    : noProxy());
        }
    }

    /** Sends a player to a server. Works from the console too, as long as someone is online here to carry the request. */
    public static final class Send implements Action<SendInput, NetworkPlayer> {

        private final NetworkService network;
        private final TaskScheduler scheduler;
        private final ServiceRegistry services;
        private final ActionExecutor executor;

        public Send(NetworkService network, TaskScheduler scheduler, ServiceRegistry services, ActionExecutor executor) {
            this.network = network;
            this.scheduler = scheduler;
            this.services = services;
            this.executor = executor;
        }

        @Override
        public ActionId id() {
            return SEND;
        }

        @Override
        public CompletableFuture<ActionResult<NetworkPlayer>> execute(ActionContext context, SendInput input) {
            return find(network, scheduler, context, input.playerName()).thenCompose(target -> {
                if (target.isEmpty()) {
                    return CompletableFuture.completedFuture(notInNetwork(input.playerName()));
                }
                return NetworkActions.<NetworkPlayer>objection(executor, context, SEND, target.get())
                        .<CompletableFuture<ActionResult<NetworkPlayer>>>map(CompletableFuture::completedFuture)
                        .orElseGet(() -> send(context, target.get(), input.server()));
            });
        }

        private CompletableFuture<ActionResult<NetworkPlayer>> send(ActionContext context, NetworkPlayer player, String serverName) {
            Optional<NetworkServer> server = server(network, serverName);
            if (server.isEmpty()) {
                return CompletableFuture.completedFuture(unknownServer(serverName));
            }
            String destination = server.get().name();
            if (player.server().equalsIgnoreCase(destination)) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.CONFLICT,
                        MessageKey.of("network.action.already-there"), player.name(), destination));
            }
            if (!server.get().online()) {
                return CompletableFuture.completedFuture(serverOffline(destination));
            }
            return scheduler.supplyOnMainThread(() -> actor(context).or(() -> Bukkit.getOnlinePlayers().stream()
                            .<Player>map(online -> online).findFirst()))
                    .thenCompose(carrier -> carrier.isEmpty()
                            ? CompletableFuture.completedFuture(ActionResult.<NetworkPlayer>failure(
                                    FailureReason.CONFLICT, MessageKey.of("network.action.no-carrier")))
                            : asTheProxyKnows(player, services)
                                    .thenCompose(known -> network.connectOther(carrier.get(), known.name(), destination))
                                    .thenApply(moved -> moved
                                            ? ActionResult.success(player, MessageKey.of("network.result.send"), player.name(), destination)
                                            : noProxy()));
        }
    }

    /** Takes the staff member to a server. Input: the server's name. */
    public static final class Connect implements Action<String, NetworkServer> {

        private final NetworkService network;
        private final TaskScheduler scheduler;

        public Connect(NetworkService network, TaskScheduler scheduler) {
            this.network = network;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return CONNECT;
        }

        @Override
        public CompletableFuture<ActionResult<NetworkServer>> execute(ActionContext context, String serverName) {
            Optional<NetworkServer> server = server(network, serverName);
            if (server.isEmpty()) {
                return CompletableFuture.completedFuture(unknownServer(serverName));
            }
            if (server.get().name().equalsIgnoreCase(network.serverName())) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.CONFLICT,
                        MessageKey.of("network.action.you-are-there"), server.get().name()));
            }
            if (!server.get().online()) {
                return CompletableFuture.completedFuture(serverOffline(server.get().name()));
            }
            return scheduler.supplyOnMainThread(() -> actor(context)).thenCompose(staff -> staff.isEmpty()
                    ? CompletableFuture.completedFuture(playerOnly())
                    : network.connect(staff.get(), server.get().name()).thenApply(moved -> moved
                            ? ActionResult.success(server.get(), MessageKey.of("network.result.connect"), server.get().name())
                            : noProxy()));
        }
    }

    /** Broadcasts a message on every server of the network. Input: the message (MiniMessage, staff-written). */
    public static final class Alert implements Action<String, Integer> {

        private final NetworkService network;
        private final MessageService messages;
        private final TaskScheduler scheduler;

        public Alert(NetworkService network, MessageService messages, TaskScheduler scheduler) {
            this.network = network;
            this.messages = messages;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return ALERT;
        }

        @Override
        public CompletableFuture<ActionResult<Integer>> execute(ActionContext context, String message) {
            deliver(message.trim());
            network.publish(ALERT_TOPIC, Map.of("message", message.trim()));
            int servers = (int) network.servers().stream().filter(server -> server.online() && server.universalAdmin()).count();
            return CompletableFuture.completedFuture(ActionResult.success(servers, MessageKey.of("network.result.alert"),
                    Integer.toString(Math.max(1, servers))));
        }

        /** Shows an alert to everyone on this server, each in their language, and to the console. */
        public void deliver(String message) {
            // The text is written by staff with the alert permission, like a
            // broadcast - its MiniMessage formatting is wanted.
            MessageKey format = MessageKey.of("network.alert.format");
            Object text = MessageService.markup(message);
            scheduler.runOnMainThread(() -> {
                Bukkit.getOnlinePlayers().forEach(player ->
                        player.sendMessage(ComponentMessages.render(messages.get(player, format, text))));
                Bukkit.getConsoleSender().sendMessage(ComponentMessages.render(
                        LocaleScope.call(null, () -> messages.get(format, text))));
            });
        }
    }
}
