package dev.universaladmin.modules.chat.action;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.chat.StaffChat;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.ChatPermissions;
import dev.universaladmin.modules.chat.ChatService;
import dev.universaladmin.modules.chat.ChatSettings;
import dev.universaladmin.modules.chat.StaffChatHub;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.player.Whereabouts;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Every action of the Chat module. Each one changes {@link ChatService}
 * state and/or delivers messages on the main thread; frontends (commands,
 * the chat GUI, the chat listener for staff chat) only call these.
 */
public final class ChatActions {

    public static final ActionId LOCK = ActionId.core("chat.lock");
    public static final ActionId UNLOCK = ActionId.core("chat.unlock");
    public static final ActionId SLOW_MODE = ActionId.core("chat.slowmode");
    public static final ActionId CLEAR = ActionId.core("chat.clear");
    public static final ActionId STAFF_MESSAGE = ActionId.core("chat.staff.message");
    public static final ActionId STAFF_TOGGLE = ActionId.core("chat.staff.toggle");

    private ChatActions() {
    }

    /** Tells every player in their own language, and the console in the server's. */
    private static void broadcast(MessageService messages, TaskScheduler scheduler, MessageKey key, Object... args) {
        scheduler.runOnMainThread(() -> {
            for (Player player : Bukkit.getOnlinePlayers()) {
                player.sendMessage(ComponentMessages.render(messages.get(player, key, args)));
            }
            Bukkit.getConsoleSender().sendMessage(LocaleScope.call(null, () -> ComponentMessages.render(messages.get(key, args))));
        });
    }

    /** Locks or unlocks the public chat and tells everyone. Result: whether anything changed. */
    public static final class SetLock implements Action<Void, Boolean> {

        private final boolean lock;
        private final ChatService chat;
        private final MessageService messages;
        private final TaskScheduler scheduler;

        public SetLock(boolean lock, ChatService chat, MessageService messages, TaskScheduler scheduler) {
            this.lock = lock;
            this.chat = chat;
            this.messages = messages;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return lock ? LOCK : UNLOCK;
        }

        @Override
        public CompletableFuture<ActionResult<Boolean>> execute(ActionContext context, Void input) {
            if (!chat.setLocked(lock)) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.CONFLICT,
                        MessageKey.of(lock ? "chat.already-locked" : "chat.already-unlocked")));
            }
            broadcast(messages, scheduler, MessageKey.of(lock ? "chat.locked-broadcast" : "chat.unlocked-broadcast"),
                    context.actor().displayName());
            return CompletableFuture.completedFuture(ActionResult.success(true));
        }
    }

    /** Sets slow mode ({@link Duration#ZERO} = off) and tells everyone. */
    public static final class SetSlowMode implements Action<Duration, Duration> {

        private final ChatService chat;
        private final MessageService messages;
        private final TaskScheduler scheduler;

        public SetSlowMode(ChatService chat, MessageService messages, TaskScheduler scheduler) {
            this.chat = chat;
            this.messages = messages;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return SLOW_MODE;
        }

        @Override
        public CompletableFuture<ActionResult<Duration>> execute(ActionContext context, Duration delay) {
            chat.setSlowMode(delay);
            if (delay.isZero()) {
                broadcast(messages, scheduler, MessageKey.of("chat.slowmode-off-broadcast"), context.actor().displayName());
            } else {
                broadcast(messages, scheduler, MessageKey.of("chat.slowmode-broadcast"),
                        DurationParser.format(delay), context.actor().displayName());
            }
            return CompletableFuture.completedFuture(ActionResult.success(delay));
        }
    }

    /** Pushes the chat history of everyone without {@link ChatPermissions#BYPASS} out of view. */
    public static final class Clear implements Action<Void, Integer> {

        private final MessageService messages;
        private final SettingsService settings;
        private final TaskScheduler scheduler;

        public Clear(MessageService messages, SettingsService settings, TaskScheduler scheduler) {
            this.messages = messages;
            this.settings = settings;
            this.scheduler = scheduler;
        }

        @Override
        public ActionId id() {
            return CLEAR;
        }

        @Override
        public CompletableFuture<ActionResult<Integer>> execute(ActionContext context, Void input) {
            int lines = settings.get(ChatSettings.CLEAR_LINES);
            String actor = context.actor().displayName();
            return scheduler.supplyOnMainThread(() -> {
                List<Player> cleared = new ArrayList<>();
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (!player.hasPermission(ChatPermissions.BYPASS.value())) {
                        for (int i = 0; i < lines; i++) {
                            player.sendMessage(Component.empty());
                        }
                        cleared.add(player);
                    }
                    player.sendMessage(ComponentMessages.render(messages.get(player, MessageKey.of("chat.cleared-broadcast"), actor)));
                }
                int seen = Whereabouts.seen(context, cleared);
                return ActionResult.success(seen, MessageKey.of("chat.clear-done"), Integer.toString(seen));
            });
        }
    }

    /**
     * Sends one staff chat message to every online player with
     * {@link ChatPermissions#STAFF_CHAT} - in network mode on every server,
     * tagged there with the name of the server it came from.
     */
    public static final class StaffMessage implements Action<String, Void> {

        /** The network channel staff chat travels on between servers. */
        public static final String NETWORK_TOPIC = "chat.staff";

        private final MessageService messages;
        private final SettingsService settings;
        private final TaskScheduler scheduler;
        private final Logger logger;
        private final NetworkService network;
        private final StaffChatHub hub;

        public StaffMessage(MessageService messages, SettingsService settings, TaskScheduler scheduler, Logger logger,
                NetworkService network, StaffChatHub hub) {
            this.messages = messages;
            this.settings = settings;
            this.scheduler = scheduler;
            this.logger = logger;
            this.network = network;
            this.hub = hub;
        }

        @Override
        public ActionId id() {
            return STAFF_MESSAGE;
        }

        @Override
        public CompletableFuture<ActionResult<Void>> execute(ActionContext context, String message) {
            String sender = context.actor().displayName();
            UUID senderId = context.actor().playerId();
            deliver(sender, senderId, message.trim(), null, null);
            // A server on an older version only knows the name, and shows that.
            network.publish(NETWORK_TOPIC, senderId == null ? Map.of("sender", sender, "message", message.trim())
                    : Map.of("sender", sender, "player", senderId.toString(), "message", message.trim()));
            hub.fire(new StaffChat.Message(sender, message.trim(), null, null));
            return CompletableFuture.completedFuture(ActionResult.success(null));
        }

        /**
         * Shows a staff chat line to the staff on this server; {@code server} is
         * where it was written ({@code null} for here), {@code via} the bridge it
         * came through ({@code null} if written in game). Whoever may not look
         * behind nicks reads the nick of {@code senderId}, the console and the
         * bridges the real name.
         *
         * @param senderId {@code null} if it is not known who that is, or no player
         */
        public void deliver(String sender, UUID senderId, String message, String server, String via) {
            // Built for each staff member, in their language.
            Function<String, Component> rendered = name -> ComponentMessages.render(via == null
                    ? server == null
                            ? messages.get(MessageKey.of("chat.staff.format"), name, message)
                            : messages.get(MessageKey.of("chat.staff.format-network"), name, message, server)
                    : server == null
                            ? messages.get(MessageKey.of("chat.staff.format-via"), name, message, via)
                            : messages.get(MessageKey.of("chat.staff.format-network-via"), name, message, server, via));
            boolean console = settings.get(ChatSettings.STAFF_CHAT_CONSOLE);
            scheduler.runOnMainThread(() -> {
                for (Player player : Bukkit.getOnlinePlayers()) {
                    if (player.hasPermission(ChatPermissions.STAFF_CHAT.value())) {
                        String name = PlayerNames.shownTo(player, senderId, sender);
                        player.sendMessage(LocaleScope.call(messages.localeOf(player), () -> rendered.apply(name)));
                    }
                }
                if (console) {
                    logger.info("[Staff]" + (server == null ? "" : " [" + server + "]") + (via == null ? "" : " [" + via + "]")
                            + " " + sender + ": " + message);
                }
            });
        }
    }

    /** Switches "everything I type goes to staff chat" for the actor. Result: the new state. */
    public static final class ToggleStaffChat implements Action<Void, Boolean> {

        private final ChatService chat;

        public ToggleStaffChat(ChatService chat) {
            this.chat = chat;
        }

        @Override
        public ActionId id() {
            return STAFF_TOGGLE;
        }

        @Override
        public CompletableFuture<ActionResult<Boolean>> execute(ActionContext context, Void input) {
            UUID playerId = context.actor().playerId();
            if (playerId == null) {
                return CompletableFuture.completedFuture(ActionResult.failure(FailureReason.VALIDATION, MessageKey.of("command.error.player-only")));
            }
            boolean enabled = chat.toggleStaffChat(playerId);
            return CompletableFuture.completedFuture(ActionResult.success(enabled, MessageKey.of("chat.staff.toggled"),
                    MessageKey.of(enabled ? "moderation.gui.status.on" : "moderation.gui.status.off")));
        }
    }
}
