package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandRegistry;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.AlertChoices;
import dev.universaladmin.notification.DefaultStaffAlerts;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.status.Nicks;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.json.JSONComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** What staff read when a rule found something, here and on another server. */
class ProtectionNoticesTest {

    private static final String NOTIFY = ProtectionPermissions.NOTIFY.value();
    private static final ViolationService.Offender NICKED = new ViolationService.Offender(UUID.randomUUID(), "Steve", "Alex");

    private final Map<Player, List<Component>> received = new HashMap<>();
    private final CommandRegistry commands = mock(CommandRegistry.class);
    private final NetworkService network = mock(NetworkService.class);
    private final ProtectionFixture fixture = new ProtectionFixture();
    private final List<String> log = new ArrayList<>();
    private final Logger logger = ProtectionFixture.logInto(log);
    private final ServiceRegistry services = new ServiceRegistry();
    private MockedStatic<Bukkit> bukkit;
    private ProtectionNotices notices;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        AdminCommand moderate = mock(AdminCommand.class);
        when(moderate.permission()).thenReturn(PermissionNode.core("moderation.view"));
        when(commands.find(anyString())).thenReturn(Optional.empty());
        when(commands.find("moderate")).thenReturn(Optional.of(moderate));
        notices = new ProtectionNotices(RealMessages.load("en_US"), commands, ProtectionFixture.IMMEDIATE, network, fixture.settings, logger,
                new DefaultStaffAlerts(services));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    private Player viewer(UUID id, String... permissions) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(id);
        when(player.locale()).thenReturn(Locale.US);
        Set<String> has = Set.of(permissions);
        when(player.hasPermission(anyString())).thenAnswer(call -> has.contains(call.<String>getArgument(0)));
        List<Component> messages = new ArrayList<>();
        received.put(player, messages);
        doAnswer(call -> messages.add(call.getArgument(0))).when(player).sendMessage(any(Component.class));
        return player;
    }

    private String shown(Player player) {
        return String.join("\n", received.get(player).stream().map(MessageComponents::plain).toList());
    }

    private static ViolationService.Notice notice(Surface surface, String text) {
        return new ViolationService.Notice(NICKED, ProtectionRule.ADVERTISING, surface, Reaction.BLOCK, text);
    }

    @Test
    void onlyWhoMayKnowSeesTheNameBehindANick() {
        Player knows = viewer(UUID.randomUUID(), NOTIFY, Nicks.SEE_REAL_NAME.value(), "universaladmin.moderation.view");
        Player other = viewer(UUID.randomUUID(), NOTIFY);
        Player player = viewer(UUID.randomUUID());
        Player writer = viewer(NICKED.id(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(knows, other, player, writer));

        notices.found(notice(Surface.CHAT, "<red>join example.com"));

        assertEquals("[Chat] Alex (Steve) - Advertising, not sent: <red>join example.com [Mute]", shown(knows));
        assertEquals("[Chat] Alex - Advertising, not sent: <red>join example.com", shown(other));
        assertEquals("", shown(player));
        assertEquals("", shown(writer));
        String json = JSONComponentSerializer.json().serialize(received.get(knows).getFirst());
        assertTrue(json.contains("/admin moderate Steve mute"), json);
        assertFalse(JSONComponentSerializer.json().serialize(received.get(other).getFirst()).contains("Steve"));
    }

    /** Then the list protects less than its owner believes. */
    @Test
    void whoSwitchedTheAlertOffStillHearsThatAnExpressionIsNoLongerChecked() {
        Player quiet = viewer(UUID.randomUUID(), NOTIFY);
        Player other = viewer(UUID.randomUUID(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(quiet, other));
        services.register(AlertChoices.class, (player, kind) -> player.equals(quiet.getUniqueId()) && kind.equals(ProtectionNotices.ALERT.id()));

        notices.found(notice(Surface.CHAT, "join example.com"));
        assertEquals("", shown(quiet));
        assertFalse(shown(other).isEmpty());

        notices.switchedOff("(a+)+");
        assertTrue(shown(quiet).contains("(a+)+"), shown(quiet));
    }

    @Test
    void theLogHasTheTextOnlyIfViolationsAreKept() {
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of());

        notices.found(notice(Surface.COMMAND, "join example.com"));
        fixture.with("keep-violations", "0s");
        notices.found(notice(Surface.COMMAND, "join example.com"));

        assertEquals(List.of("[Chat protection] Steve, advertising (block, command): join example.com",
                "[Chat protection] Steve, advertising (block, command)"), log);
    }

    @Test
    void staffHearAtOnceThatAnExpressionWasSwitchedOff() {
        Player staff = viewer(UUID.randomUUID(), NOTIFY);
        Player player = viewer(UUID.randomUUID());
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(staff, player));

        notices.switchedOff("regex:(a+)+b");

        assertEquals("[Chat] regex:(a+)+b takes too long to check. This entry of the word list is off until the next /admin reload.", shown(staff));
        assertEquals("", shown(player));
    }

    @Test
    void theOtherServersOfTheNetworkReadTheSame() {
        Player here = viewer(UUID.randomUUID(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(here));
        List<Map<String, String>> sent = new ArrayList<>();
        doAnswer(call -> sent.add(call.getArgument(1))).when(network).publish(anyString(), any());

        notices.found(notice(Surface.SIGN, "join\nexample.com"));
        assertEquals("[Chat] Alex - Advertising, not sent (Signs): join example.com", shown(here));
        received.get(here).clear();
        notices.onMessage(new NetworkMessage(ProtectionNotices.NETWORK_TOPIC, "survival", sent.getFirst(), Instant.now()));

        assertEquals("[Chat] [survival] Alex - Advertising, not sent (Signs): join example.com", shown(here));
    }

    /** What is sent to the other servers is kept in a table for some minutes. */
    @Test
    void whoKeepsNoViolationsSendsNoTextThroughTheNetwork() {
        Player here = viewer(UUID.randomUUID(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(here));
        List<Map<String, String>> sent = new ArrayList<>();
        doAnswer(call -> sent.add(call.getArgument(1))).when(network).publish(anyString(), any());
        fixture.with("keep-violations", "0s");

        notices.found(notice(Surface.COMMAND, "join example.com"));

        assertEquals("[Chat] Alex - Advertising, not sent (Private messages): join example.com", shown(here));
        assertFalse(sent.getFirst().values().stream().anyMatch(value -> value.contains("example")), sent::toString);
        received.get(here).clear();
        notices.onMessage(new NetworkMessage(ProtectionNotices.NETWORK_TOPIC, "survival", sent.getFirst(), Instant.now()));
        assertEquals("[Chat] [survival] Alex - Advertising, not sent (Private messages): (text not passed on)", shown(here));
    }

    @Test
    void staffHearThatSomebodyIsProtected() {
        Player knows = viewer(UUID.randomUUID(), NOTIFY, Nicks.SEE_REAL_NAME.value());
        Player other = viewer(UUID.randomUUID(), NOTIFY);
        Player offender = viewer(NICKED.id(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(knows, other, offender));

        notices.isProtected(NICKED, ProtectionRule.CAPS, 3, Duration.ofMinutes(10));

        assertEquals("[Chat] Alex (Steve) would have been punished (Capital letters: 3 violations in 10m), but is protected.", shown(knows));
        assertEquals("[Chat] Alex would have been punished (Capital letters: 3 violations in 10m), but is protected.", shown(other));
        assertEquals("", shown(offender));
        assertEquals(List.of("[Chat protection] Steve would have been punished for 3 violations of caps in 10m, but is protected."), log);
    }

    @Test
    void whatANewerVersionSendsDoesNoHarm() {
        Player here = viewer(UUID.randomUUID(), NOTIFY);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(here));

        notices.onMessage(new NetworkMessage(ProtectionNotices.NETWORK_TOPIC, "survival",
                Map.of("player", UUID.randomUUID().toString(), "rule", "emoji", "text", "x"), Instant.now()));
        notices.onMessage(new NetworkMessage(ProtectionNotices.NETWORK_TOPIC, "survival", Map.of("rule", "caps"), Instant.now()));

        assertEquals("", shown(here));
    }
}
