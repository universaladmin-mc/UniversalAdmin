package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/** One message, however many plugins have an update. */
class UpdateNoticesTest {

    private static final AlertKind ALERT = CoreAlert.of("updates", PermissionNode.core("update.notify"), Material.NETHER_STAR);

    private final StaffAlerts alerts = mock(StaffAlerts.class);
    private final MessageService messages = RealMessages.load("en_US");
    private final SettingsService settings = mock(SettingsService.class);

    UpdateNoticesTest() {
        when(settings.get(CoreSettings.UPDATE_CHECK_ENABLED)).thenReturn(true);
    }

    @Test
    void namesEveryPluginInOneMessageAndLeadsToTheList() {
        UpdateBench bench = new UpdateBench("3.0.0").extension("Tab", "2.0.0", "2.1.0").extension("Vault", "2.0.0", "2.0.0");
        bench.look();
        bench.confirm("Tab");
        Player owner = player(true);
        Player helper = player(false);
        when(alerts.receivers(ALERT)).thenReturn(List.of(owner, helper));

        new UpdateNotices(bench.state, alerts, ALERT, messages, settings).tellStaff();

        assertEquals("[Updates] New versions: UniversalAdmin 3.0.0\n[Updates] Downloaded, in use after the next restart: Tab 2.1.0 [Show]", told(owner));
        assertEquals("[Updates] New versions: UniversalAdmin 3.0.0\n[Updates] Downloaded, in use after the next restart: Tab 2.1.0", told(helper),
                "a button that is refused is no use");
    }

    @Test
    void aWithdrawnVersionThatWaitsIsSaid() {
        UpdateBench bench = new UpdateBench("2.7.0");
        bench.look();
        bench.confirm(null);
        bench.release(UpdateBench.CORE, "2.5.0");
        bench.later(UpdateFinder.REMEMBERED.plusSeconds(1));
        bench.look();
        Player helper = player(false);

        new UpdateNotices(bench.state, alerts, ALERT, messages, settings).tell(helper);

        assertEquals("[Updates] Downloaded, in use after the next restart: UniversalAdmin 2.7.0\n[Updates] One of them is not the newest "
                + "version on GitHub any more and was probably withdrawn: UniversalAdmin 2.7.0", told(helper));
    }

    @Test
    void saysNothingWhenEverythingIsUpToDate() {
        UpdateBench bench = new UpdateBench("2.5.0");
        bench.look();
        Player owner = player(true);

        new UpdateNotices(bench.state, alerts, ALERT, messages, settings).tell(owner);

        verify(owner, never()).sendMessage(any(Component.class));
    }

    /** Somebody typed /admin update; that is no reason to tell everybody who joins. */
    @Test
    void withTheCheckSwitchedOffOnlyWhatWaitsForTheRestartIsSaid() {
        when(settings.get(CoreSettings.UPDATE_CHECK_ENABLED)).thenReturn(false);
        UpdateBench bench = new UpdateBench("3.0.0").extension("Tab", "2.0.0", "2.1.0");
        bench.look();
        Player owner = player(true);
        UpdateNotices notices = new UpdateNotices(bench.state, alerts, ALERT, messages, settings);

        notices.tell(owner);
        verify(owner, never()).sendMessage(any(Component.class));

        bench.confirm("Tab");
        notices.tell(owner);
        assertEquals("[Updates] Downloaded, in use after the next restart: Tab 2.1.0 [Show]", told(owner));
    }

    private static Player player(boolean mayInstall) {
        Player player = mock(Player.class);
        when(player.locale()).thenReturn(Locale.US);
        when(player.hasPermission(anyString())).thenReturn(mayInstall);
        return player;
    }

    private static String told(Player player) {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(player).sendMessage(sent.capture());
        return PlainTextComponentSerializer.plainText().serialize(sent.getValue());
    }
}
