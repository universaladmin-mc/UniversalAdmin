package dev.universaladmin.modules.alerts;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiPage;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.alerts.action.ChooseAlertAction;
import dev.universaladmin.modules.alerts.command.AlertsCommand;
import dev.universaladmin.modules.alerts.jdbc.JdbcAlertChoiceRepository;
import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.notification.AlertChoices;
import dev.universaladmin.notification.AlertKind;
import dev.universaladmin.notification.CoreAlert;
import dev.universaladmin.notification.DefaultStaffAlerts;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.storage.DatabaseConfig;
import dev.universaladmin.storage.MigrationRunner;
import dev.universaladmin.storage.jdbc.DataSourceFactory;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import javax.sql.DataSource;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** What somebody switched off, and how - against a real SQLite database two servers share. */
class AlertsTest {

    private static final PermissionNode VIEW = PermissionNode.core("reports.view");
    private static final PermissionNode PERFORMANCE = PermissionNode.core("performance.view");
    private static final AlertKind REPORTS = CoreAlert.of("reports", VIEW, Material.BELL);
    private static final AlertKind LAG = CoreAlert.of("performance", PERFORMANCE, Material.REDSTONE_TORCH);
    private static final AlertKind TICKETS = new AlertKind(Key.of("tickets", "new"), VIEW,
            MessageKey.of("alerts.kind.notes.name"), MessageKey.of("alerts.kind.notes.description"), Material.PAPER);

    @TempDir
    Path dir;

    private final UUID mia = UUID.randomUUID();
    private final List<String> read = new ArrayList<>();
    private final NetworkService network = mock(NetworkService.class);
    private final GuiPage page = mock(GuiPage.class);
    private final Logger quiet = Logger.getAnonymousLogger();
    private DataSource dataSource;
    private MockedStatic<Bukkit> bukkit;
    private AlertChoiceStore lobby;
    private AlertChoiceStore survival;

    @BeforeEach
    void setUp() {
        quiet.setFilter(record -> false);
        bukkit = mockStatic(Bukkit.class);
        bukkit.when(Bukkit::isPrimaryThread).thenReturn(true);
        dataSource = DataSourceFactory.create(DatabaseConfig.sqlite("alerts.db"), dir);
        MigrationRunner runner = new MigrationRunner(dataSource, quiet);
        runner.register(new AlertsMigration());
        runner.runPending();
        survival = started(mock(NetworkService.class));
        lobby = started(network);
    }

    @AfterEach
    void tearDown() throws Exception {
        bukkit.close();
        ((AutoCloseable) dataSource).close();
    }

    private AlertChoiceStore started(NetworkService network) {
        AlertChoiceStore store = new AlertChoiceStore(new JdbcAlertChoiceRepository(dataSource, new ImmediateScheduler()), network, quiet);
        store.load();
        return store;
    }

    @Test
    void aChoiceIsForOnePersonAndSurvivesARestart() {
        lobby.choose(mia, REPORTS.id(), false).join();
        lobby.choose(mia, REPORTS.id(), false).join();

        assertTrue(lobby.switchedOff(mia, REPORTS.id()));
        assertFalse(lobby.switchedOff(mia, LAG.id()));
        assertFalse(lobby.switchedOff(UUID.randomUUID(), REPORTS.id()));
        assertTrue(started(network).switchedOff(mia, REPORTS.id()));

        lobby.choose(mia, REPORTS.id(), true).join();
        assertFalse(lobby.switchedOff(mia, REPORTS.id()));
        assertFalse(started(network).switchedOff(mia, REPORTS.id()));
    }

    @Test
    void theOtherServersOfTheNetworkHearOfIt() {
        doAnswer(call -> {
            survival.onNetworkChange(new NetworkMessage(call.getArgument(0), "lobby", call.getArgument(1), Instant.now()));
            return null;
        }).when(network).publish(eq(AlertChoiceStore.NETWORK_TOPIC), anyMap());

        lobby.choose(mia, LAG.id(), false).join();
        assertTrue(survival.switchedOff(mia, LAG.id()));
        lobby.choose(mia, LAG.id(), true).join();
        assertFalse(survival.switchedOff(mia, LAG.id()));

        survival.onNetworkChange(new NetworkMessage(AlertChoiceStore.NETWORK_TOPIC, "lobby", Map.of("player", "?"), Instant.now()));
    }

    /** The message got lost: whoever joins is looked up. */
    @Test
    void whoeverJoinsBringsTheirChoiceAlong() {
        lobby.choose(mia, LAG.id(), false).join();
        assertFalse(survival.switchedOff(mia, LAG.id()));

        survival.readAgain(mia);

        assertTrue(survival.switchedOff(mia, LAG.id()));
    }

    /** Whoever cannot be asked is told everything, and it is tried again. */
    @Test
    void aDatabaseThatIsAwayAtTheStartIsAskedAgain() {
        AlertChoiceRepository repository = mock(AlertChoiceRepository.class);
        when(repository.findAll()).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no database")))
                .thenReturn(CompletableFuture.completedFuture(Map.of(mia, Set.of(LAG.id().toString()))));
        AlertChoiceStore store = new AlertChoiceStore(repository, network, quiet);

        store.load();
        assertFalse(store.switchedOff(mia, LAG.id()));
        store.load();
        assertTrue(store.switchedOff(mia, LAG.id()));
        store.load();
        verify(repository, times(2)).findAll();
    }

    /** What was read before the click is not what counts. */
    @Test
    void aChoiceMadeWhileReadingIsNotLost() {
        AlertChoiceRepository repository = mock(AlertChoiceRepository.class);
        CompletableFuture<Map<UUID, Set<String>>> slow = new CompletableFuture<>();
        when(repository.findAll()).thenReturn(slow)
                .thenReturn(CompletableFuture.completedFuture(Map.of(mia, Set.of(LAG.id().toString()))));
        when(repository.switchOff(mia, LAG.id().toString())).thenReturn(CompletableFuture.completedFuture(null));
        AlertChoiceStore store = new AlertChoiceStore(repository, network, quiet);

        store.load();
        store.choose(mia, LAG.id(), false).join();
        slow.complete(Map.of());

        assertTrue(store.switchedOff(mia, LAG.id()));
    }

    /** One that could not be saved is not pretended to count, and does not block the next one. */
    @Test
    void aChoiceThatCannotBeSavedSaysSo() {
        AlertChoiceRepository repository = mock(AlertChoiceRepository.class);
        when(repository.switchOff(mia, LAG.id().toString()))
                .thenReturn(CompletableFuture.failedFuture(new IllegalStateException("no database")))
                .thenReturn(CompletableFuture.completedFuture(null));
        AlertChoiceStore store = new AlertChoiceStore(repository, network, quiet);
        Moderator moderator = new Moderator(store, VIEW, PERFORMANCE);

        moderator.types("performance", "off");
        assertFalse(store.switchedOff(mia, LAG.id()));
        assertFalse(read.getFirst().contains("no longer"), read.getFirst());

        moderator.types("performance", "off");
        assertTrue(store.switchedOff(mia, LAG.id()));
    }

    /** {@link #mia} at the command, with some permissions. */
    private final class Moderator {
        private final Player player = mock(Player.class);
        private final Actor actor;
        private final AlertsCommand command;
        private final ActionExecutor executor;

        Moderator(AlertChoiceStore store, PermissionNode... permissions) {
            Set<PermissionNode> has = Set.of(permissions);
            when(player.getUniqueId()).thenReturn(mia);
            when(player.locale()).thenReturn(Locale.US);
            when(player.hasPermission(any(String.class))).thenAnswer(
                    call -> has.stream().anyMatch(permission -> permission.value().equals(call.getArgument(0))));
            doAnswer(call -> read.add(PlainTextComponentSerializer.plainText().serialize(call.getArgument(0))))
                    .when(player).sendMessage(any(Component.class));
            actor = Actor.player(mia, "Mia", has::contains);
            ServiceRegistry services = new ServiceRegistry();
            services.register(AlertChoices.class, store);
            StaffAlerts alerts = new DefaultStaffAlerts(services);
            List.of(REPORTS, LAG, TICKETS).forEach(alerts::register);
            ActionRegistry actions = new ActionRegistry();
            actions.register(ActionDefinition.builder(new ChooseAlertAction(alerts, store)).notAudited().build());
            executor = new ActionExecutor(actions, mock(AuditService.class), quiet);
            command = new AlertsCommand(alerts, page);
        }

        private CommandInvocation invocation(String... args) {
            return new CommandInvocation(player, actor, "admin alerts", List.of(args), new CommandInvocation.CommandEnvironment(
                    RealMessages.load("en_US"), executor, new ImmediateScheduler(), quiet));
        }

        void types(String... args) {
            command.execute(invocation(args));
        }

        List<String> completes(String... args) {
            return command.complete(invocation(args));
        }
    }

    @Test
    void theCommandIsASwitch() {
        Moderator moderator = new Moderator(lobby, VIEW, PERFORMANCE);

        moderator.types("reports");
        assertTrue(lobby.switchedOff(mia, REPORTS.id()));
        assertTrue(read.getLast().contains("no longer told about this: New reports"), read.getLast());
        moderator.types("reports");
        assertFalse(lobby.switchedOff(mia, REPORTS.id()));
        assertTrue(read.getLast().contains("told about this again: New reports"), read.getLast());
        moderator.types("tickets:new", "OFF");
        assertTrue(lobby.switchedOff(mia, TICKETS.id()));

        read.clear();
        moderator.types("list");
        assertEquals(List.of("Your alerts (click one to switch it):", "- on New reports (reports)", "- on Performance (performance)",
                "- off Players with notes (tickets:new)"), read);

        moderator.types();
        verify(page).open(moderator.player);
        moderator.types("reports", "maybe");
        assertFalse(lobby.switchedOff(mia, REPORTS.id()));
    }

    @Test
    void anAlertOneMayNotGetIsNotThere() {
        Moderator moderator = new Moderator(lobby, VIEW);

        moderator.types("performance", "off");
        assertFalse(lobby.switchedOff(mia, LAG.id()));
        assertTrue(read.getFirst().contains("no alert performance for you"), read.getFirst());
        assertEquals(List.of("reports", "tickets:new", "list"), moderator.completes(""));
        assertEquals(List.of("on", "off"), moderator.completes("reports", ""));
        // Not through the action either, whoever calls it.
        assertInstanceOf(ActionResult.Failure.class, moderator.executor.execute(ChooseAlertAction.ID,
                new ActionContext(moderator.actor, Source.GUI), new ChooseAlertAction.Input(LAG.id().toString(), false)).join());

        read.clear();
        new Moderator(lobby).types("list");
        assertEquals(1, read.size());
        assertTrue(read.getFirst().contains("no alerts"), read.getFirst());
    }
}
