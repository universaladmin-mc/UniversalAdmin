package dev.universaladmin.modules.moderation;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.settings.SettingsService;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.util.List;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What a punishment does right away to who is online. */
class PunishmentEnforcerTest {

    private final NetworkService network = mock(NetworkService.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final MessageService messages = (key, args) -> key.value();
    private final PunishmentEnforcer enforcer = new PunishmentEnforcer(messages, settings, network, new FreezeRuntimeState());
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        when(settings.get(any())).thenReturn(true);
        doReturn("").when(settings).get(ModerationSettings.BAN_SCREEN_EXTRA_LINE);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private static Player player(String name, String address) throws UnknownHostException {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.nameUUIDFromBytes(name.getBytes()));
        when(player.getAddress()).thenReturn(new InetSocketAddress(InetAddress.getByName(address), 40_000));
        return player;
    }

    /** The second account in the same house was still playing after an IP ban, until it left by itself. */
    @Test
    void anIpBanRemovesEveryoneOnThatAddress() throws UnknownHostException {
        Player cheater = player("Cheater", "2001:db8::1");
        Player secondAccount = player("Second", "2001:db8:0:0:0:0:0:1");
        Player admin = player("Admin", "2001:db8::1");
        Player other = player("Other", "2001:db8::2");
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(cheater, secondAccount, admin, other));
        bukkit.when(() -> Bukkit.getPlayer(cheater.getUniqueId())).thenReturn(cheater);

        enforcer.enforce(Punishment.issue(PunishmentType.IP_BAN, cheater.getUniqueId(), "Cheater",
                cheater.getAddress().getAddress().getHostAddress(), admin.getUniqueId(), "Admin", "Cheating", null));

        verify(network).disconnect(eq(cheater), any());
        verify(network).disconnect(eq(secondAccount), any());
        verify(network, never()).disconnect(eq(admin), any());
        verify(network, never()).disconnect(eq(other), any());
    }

    @Test
    void aFrozenPlayerIsTakenOffTheHorse() throws UnknownHostException {
        Player rider = player("Rider", "127.0.0.1");
        bukkit.when(() -> Bukkit.getPlayer(rider.getUniqueId())).thenReturn(rider);

        enforcer.enforce(Punishment.issue(PunishmentType.FREEZE, rider.getUniqueId(), "Rider", null, null, "Admin", "Check", null));

        verify(rider).leaveVehicle();
    }
}
