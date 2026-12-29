package dev.universaladmin.modules.moderation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.moderation.PunishmentType;
import dev.universaladmin.settings.SettingsService;
import java.net.InetAddress;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.event.player.AsyncPlayerPreLoginEvent;
import org.junit.jupiter.api.Test;

/** An IP ban applies however its IPv6 address was written down. */
class IpBanLoginTest {

    @Test
    void anImportedBanInTheShortFormApplies() throws Exception {
        UUID id = UUID.randomUUID();
        Punishment ban = Punishment.issue(PunishmentType.IP_BAN, UUID.randomUUID(), "IP address", "2001:db8::7", null, "CONSOLE", "alts", null);
        PunishmentService punishments = mock(PunishmentService.class);
        when(punishments.activeBan(id)).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
        when(punishments.activeIpBan(any())).thenAnswer(call -> CompletableFuture.completedFuture(
                Optional.of(ban).filter(found -> found.targetIp().equals(call.getArgument(0)))));
        AsyncPlayerPreLoginEvent event = mock(AsyncPlayerPreLoginEvent.class);
        when(event.getUniqueId()).thenReturn(id);
        when(event.getLoginResult()).thenReturn(AsyncPlayerPreLoginEvent.Result.ALLOWED);
        when(event.getAddress()).thenReturn(InetAddress.getByName("2001:db8:0:0:0:0:0:7"));

        Component screen = Component.text("banned");
        PunishmentEnforcer enforcer = mock(PunishmentEnforcer.class);
        when(enforcer.banScreen(ban)).thenReturn(screen);

        new ModerationJoinListener(punishments, new FreezeRuntimeState(), enforcer, mock(ModerationPlayerStatus.class),
                new LoginGuard(mock(SettingsService.class), mock(MessageService.class), Logger.getAnonymousLogger())).onPreLogin(event);

        verify(event).disallow(AsyncPlayerPreLoginEvent.Result.KICK_BANNED, screen);
    }
}
