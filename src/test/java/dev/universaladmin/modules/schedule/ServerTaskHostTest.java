package dev.universaladmin.modules.schedule;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActorType;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.StatusToggleRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.AlertChoices;
import dev.universaladmin.notification.DefaultStaffAlerts;
import dev.universaladmin.notification.InGameNotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;

/** What staff read about a task, and which buttons they get with it. */
class ServerTaskHostTest {

    private static final String MANAGE = "universaladmin.schedule.manage";
    private static final String RESTART = "universaladmin.server.restart";
    private static final String FAILED = "[Schedule] Nightly restart failed: command failed: <red>say hi";

    private final MessageService messages = RealMessages.load("en_US");
    private final ActionExecutor actions = mock(ActionExecutor.class);
    private final NetworkService network = mock(NetworkService.class);
    private final Map<String, List<Component>> received = new HashMap<>();
    private final Player admin = player("Admin", MANAGE, RESTART);
    private final Player builder = player("Builder", MANAGE);
    private final Player guest = player("Guest", RESTART);
    private final ScheduledTask restart = new ScheduledTask(7, "Nightly restart", null, true, new SchedulePlan.Every(60),
            Key.core("restart"), TaskOptions.NONE, "Admin", Instant.EPOCH, Instant.EPOCH);
    private final TaskOutcome commandFailed = TaskOutcome.failed(MessageKey.of("schedule.commands.failed"), "<red>say hi");
    private final Set<UUID> switchedOff = new HashSet<>();
    private MockedStatic<Bukkit> bukkit;
    private ServerTaskHost host;

    @BeforeEach
    void setUp() {
        bukkit = mockStatic(Bukkit.class);
        List<Player> online = List.of(admin, builder, guest);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(online);
        online.forEach(player -> {
            UUID id = player.getUniqueId();
            bukkit.when(() -> Bukkit.getPlayer(id)).thenReturn(player);
        });
        TaskKind kind = mock(TaskKind.class);
        when(kind.id()).thenReturn(restart.kind());
        when(kind.name()).thenReturn(MessageKey.of("server.task.restart.name"));
        when(kind.permissions(any())).thenReturn(List.of(PermissionNode.core("server.restart")));
        TaskKindRegistry registry = new TaskKindRegistry();
        registry.register(kind);
        Kinds kinds = new Kinds(registry, Logger.getLogger("server-task-host-test"));
        ScheduleTexts texts = new ScheduleTexts(messages, kinds, () -> "en_US");
        AlertChoices choices = mock(AlertChoices.class);
        when(choices.switchedOff(any(), eq(ScheduleAlerts.TASKS.id()))).thenAnswer(call -> switchedOff.contains(call.<UUID>getArgument(0)));
        ServiceRegistry services = new ServiceRegistry();
        services.register(AlertChoices.class, choices);
        StaffAlerts alerts = new DefaultStaffAlerts(services);
        host = new ServerTaskHost(actions, new InGameNotificationService(mock(StatusToggleRegistry.class), messages, alerts), alerts,
                messages, network, new TaskRules(kinds, texts, network, false), texts);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    /** Otherwise an admin could plan against the owner what the ranks do not let them do. */
    @Test
    void whatATaskDoesToSomebodyAsksWhoProtectsThem() {
        ActionId kick = ActionId.core("test.kick");
        host.run(kick, "Olivia");

        ArgumentCaptor<ActionContext> context = ArgumentCaptor.forClass(ActionContext.class);
        verify(actions).execute(eq(kick), context.capture(), eq("Olivia"));
        assertEquals(ActorType.AUTOMATIC, context.getValue().actor().type());
        assertEquals("UniversalAdmin", context.getValue().actor().displayName());
    }

    @Test
    void whoMayNotPostponeGetsNoButtonForIt() {
        host.tellStaff(restart, Instant.ofEpochSecond(1_781_056_800), LocalTime.of(4, 0), Duration.ofMinutes(15));

        String text = "[Schedule] Nightly restart: Restart at 04:00 (in 15 min). [Skip]";
        assertEquals(List.of(text + " [+30 min] [+1 h]"), texts("Admin"));
        assertEquals(List.of("/admin schedule skip #7 @1781056800", "/admin schedule postpone #7 30m @1781056800", "/admin schedule postpone #7 1h @1781056800"), buttons("Admin"));
        assertEquals(List.of(text), texts("Builder"));
        assertEquals(List.of("/admin schedule skip #7 @1781056800"), buttons("Builder"));
        assertEquals(List.of(), texts("Guest"));
    }

    /** Of a network, with the right to everything here: this task stops the other servers as well. */
    @Test
    void whoMayNotDecideAboutOtherServersGetsNoButtons() {
        when(network.enabled()).thenReturn(true);
        when(network.serverName()).thenReturn("build");
        host.tellStaff(restart, Instant.ofEpochSecond(1_781_056_800), LocalTime.of(4, 0), Duration.ofMinutes(15));

        assertEquals(List.of("[Schedule] Nightly restart: Restart at 04:00 (in 15 min)."), texts("Admin"));
        assertEquals(List.of(), buttons("Admin"));
    }

    @Test
    void aFailureIsToldWithItsReason() {
        host.tellFailure(restart, commandFailed);

        assertEquals(List.of(FAILED + " [Show]"), texts("Admin"));
        assertEquals(List.of("/admin schedule info #7"), buttons("Builder"));
        assertEquals(List.of(), texts("Guest"));
        verify(network, never()).publish(anyString(), any());
    }

    /** The other server has its own last runs: "show" would lead to those. */
    @Test
    @SuppressWarnings("unchecked")
    void theOtherServersOfANetworkSayWhereItFailed() {
        when(network.enabled()).thenReturn(true);
        host.tellFailure(restart, commandFailed);
        ArgumentCaptor<Map<String, String>> payload = ArgumentCaptor.forClass(Map.class);
        verify(network).publish(eq(ServerTaskHost.FAILED_TOPIC), payload.capture());
        received.clear();

        host.onMessage(new NetworkMessage(ServerTaskHost.FAILED_TOPIC, "survival", payload.getValue(), Instant.EPOCH));

        assertEquals(List.of("[survival] " + FAILED), texts("Admin"));
        assertEquals(List.of(), buttons("Admin"));
        assertEquals(List.of(), texts("Guest"));
    }

    @Test
    void whoSwitchedItOffIsToldNeitherOfARestartNorOfAFailure() {
        switchedOff.add(admin.getUniqueId());
        host.tellStaff(restart, Instant.ofEpochSecond(1_781_056_800), LocalTime.of(4, 0), Duration.ofMinutes(15));
        host.tellFailure(restart, commandFailed);
        host.onMessage(new NetworkMessage(ServerTaskHost.FAILED_TOPIC, "survival",
                Map.of("task", "Nightly restart", "outcome", Outcomes.encode(commandFailed)), Instant.EPOCH));

        assertEquals(List.of(), texts("Admin"));
        assertEquals(3, texts("Builder").size());
    }

    private Player player(String name, String... permissions) {
        Player player = mock(Player.class);
        when(player.getUniqueId()).thenReturn(UUID.nameUUIDFromBytes(name.getBytes()));
        when(player.locale()).thenReturn(Locale.US);
        for (String permission : permissions) {
            when(player.hasPermission(permission)).thenReturn(true);
        }
        doAnswer(call -> received.computeIfAbsent(name, key -> new ArrayList<>()).add(call.getArgument(0)))
                .when(player).sendMessage(any(Component.class));
        return player;
    }

    private List<String> texts(String player) {
        return received.getOrDefault(player, List.of()).stream().map(PlainTextComponentSerializer.plainText()::serialize).toList();
    }

    private List<String> buttons(String player) {
        List<String> commands = new ArrayList<>();
        received.getOrDefault(player, List.of()).forEach(message -> collect(message, commands));
        return commands;
    }

    private static void collect(Component message, List<String> commands) {
        if (message.clickEvent() != null && message.clickEvent().payload() instanceof ClickEvent.Payload.Text text
                && !commands.contains(text.value())) {
            commands.add(text.value());
        }
        message.children().forEach(child -> collect(child, commands));
    }
}
