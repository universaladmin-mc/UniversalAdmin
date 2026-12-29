package dev.universaladmin.modules.chat;

import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.command.CommandMap;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Chat lock and slow mode as players meet them. */
class ChatRulesTest {

    private final ChatService chat = new ChatService();
    private final Player player = mock(Player.class);
    private final MessageService messages = new PerPlayerMessages();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(UUID.randomUUID());
        CommandMap commands = mock(CommandMap.class);
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(Bukkit::getCommandMap).thenReturn(commands);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void theLockCoversMe() {
        ChatListener listener = new ChatListener(chat, mock(ActionExecutor.class), mock(SettingsService.class), messages);
        chat.setLocked(true);

        verify(command(listener, "/me waves")).setCancelled(true);
        verify(command(listener, "/minecraft:me waves")).setCancelled(true);
        verify(command(listener, "/menu"), never()).setCancelled(true);

        chat.setLocked(false);
        verify(command(listener, "/me waves"), never()).setCancelled(true);
    }

    private PlayerCommandPreprocessEvent command(ChatListener listener, String message) {
        PlayerCommandPreprocessEvent event = mock(PlayerCommandPreprocessEvent.class);
        when(event.getPlayer()).thenReturn(player);
        when(event.getMessage()).thenReturn(message);
        listener.onCommand(event);
        return event;
    }

    /** A German admin locks the chat: everyone else still reads it in their own language, the console in the server's. */
    @Test
    void everyoneReadsTheAnnouncementInTheirLanguage() {
        Player german = mock(Player.class);
        when(german.locale()).thenReturn(Locale.GERMANY);
        when(player.locale()).thenReturn(Locale.US);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(german, player));
        bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
        ChatActions.SetLock lock = new ChatActions.SetLock(true, chat, messages, new Direct());

        LocaleScope.run("de_DE", () -> lock.execute(new ActionContext(Actor.console(), Source.GUI), null).join());

        verify(german).sendMessage(Component.text("chat.locked-broadcast in de_DE"));
        verify(player).sendMessage(Component.text("chat.locked-broadcast in en_US"));
        verify(console).sendMessage(Component.text("chat.locked-broadcast in the server language"));
    }

    @Test
    void leavingAndJoiningDoesNotEndTheSlowMode() {
        chat.setSlowMode(Duration.ofMinutes(5));
        chat.check(player.getUniqueId(), false);

        chat.forget(player.getUniqueId());

        assertInstanceOf(ChatService.Decision.SlowMode.class, chat.check(player.getUniqueId(), false));
    }

    private static final class PerPlayerMessages implements MessageService {

        @Override
        public String get(MessageKey key, Object... args) {
            return key.value() + " in " + (LocaleScope.current() == null ? "the server language" : LocaleScope.current());
        }

        @Override
        public String get(String locale, MessageKey key, Object... args) {
            return LocaleScope.call(locale, () -> get(key, args));
        }

        @Override
        public String localeOf(Player who) {
            return who.locale() == null ? null : who.locale().toString();
        }
    }

    private static final class Direct implements TaskScheduler {

        @Override
        public <T> CompletableFuture<T> supplyAsync(Supplier<T> task) {
            return CompletableFuture.completedFuture(task.get());
        }

        @Override
        public CompletableFuture<Void> runAsync(Runnable task) {
            task.run();
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public void runOnMainThread(Runnable task) {
            task.run();
        }

        @Override
        public void close() {
        }
    }
}
