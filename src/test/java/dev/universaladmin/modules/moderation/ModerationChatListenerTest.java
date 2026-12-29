package dev.universaladmin.modules.moderation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.login.UncheckedLogin;
import dev.universaladmin.moderation.PunishmentType;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import io.papermc.paper.event.player.AsyncChatEvent;
import java.sql.SQLException;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

/** The mute check of the chat: from memory, and from the database only for players it does not know yet. */
class ModerationChatListenerTest {

    private static final Component MUTED = Component.text("You are muted");

    private final UUID id = UUID.randomUUID();
    private final Punishment mute = Punishment.issue(PunishmentType.MUTE, id, "Steve", null, null, "Admin", "Spam", null);
    private final Player player = mock(Player.class);
    private final AsyncChatEvent event = mock(AsyncChatEvent.class);
    private final PunishmentService punishments = mock(PunishmentService.class);
    private final ModerationPlayerStatus status = mock(ModerationPlayerStatus.class);
    private final PunishmentEnforcer enforcer = mock(PunishmentEnforcer.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = mock(MessageService.class);
    private final ModerationChatListener listener = new ModerationChatListener(punishments, status, enforcer,
            new LoginGuard(settings, messages, Logger.getAnonymousLogger()), messages, Logger.getAnonymousLogger());

    @BeforeEach
    void setUp() {
        when(player.getUniqueId()).thenReturn(id);
        when(player.getName()).thenReturn("Steve");
        when(event.getPlayer()).thenReturn(player);
        when(event.isAsynchronous()).thenReturn(true);
        when(enforcer.muteNoticeFor(player, mute)).thenReturn(MUTED);
        when(messages.get(eq(player), eq(MessageKey.of("moderation.enforcement.chat-unchecked")), any(Object[].class)))
                .thenReturn("Not sent");
        when(status.chatMutePunishment(id)).thenReturn(Optional.empty());
    }

    @Test
    void aPlayerInMemoryCostsNoQuery() {
        when(status.loaded(id)).thenReturn(true);

        listener.onChat(event);
        verify(event, never()).setCancelled(anyBoolean());

        when(status.chatMutePunishment(id)).thenReturn(Optional.of(mute));
        listener.onChat(event);

        verify(event).setCancelled(true);
        verify(player).sendMessage(MUTED);
        verify(punishments, never()).activeChatMute(any());
    }

    @Test
    void aPlayerNotLoadedYetIsLookedUp() {
        when(punishments.activeChatMute(id)).thenReturn(CompletableFuture.completedFuture(Optional.of(mute)));

        listener.onChat(event);

        verify(event).setCancelled(true);
        verify(player).sendMessage(MUTED);
    }

    @Test
    void withoutAnAnswerTheRuleOfTheLoginDecides() {
        when(punishments.activeChatMute(id)).thenReturn(
                CompletableFuture.failedFuture(new IllegalStateException(new SQLException("database is locked"))));
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.ALLOW);
        listener.onChat(event);
        verify(event, never()).setCancelled(anyBoolean());

        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.REFUSE);
        listener.onChat(event);
        verify(event).setCancelled(true);
        verify(player).sendMessage(Component.text("Not sent"));
    }

    /** Player#chat from another plugin runs on the main thread. */
    @Test
    void theMainThreadNeverAsksTheDatabase() {
        when(event.isAsynchronous()).thenReturn(false);
        when(settings.get(CoreSettings.DATABASE_WHEN_LOGIN_CHECK_FAILS)).thenReturn(UncheckedLogin.ALLOW);

        listener.onChat(event);

        verify(punishments, never()).activeChatMute(any());
    }
}
