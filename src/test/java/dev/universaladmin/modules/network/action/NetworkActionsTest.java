package dev.universaladmin.modules.network.action;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.PlayerDirectory;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.network.NetworkServer;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.NetworkVisibility;
import dev.universaladmin.scheduler.ImmediateScheduler;
import dev.universaladmin.scheduler.TaskScheduler;
import java.time.Instant;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

class NetworkActionsTest {

    private static final UUID STAFF = UUID.randomUUID();
    private static final UUID STEVE = UUID.randomUUID();
    private static final NetworkPlayer ELSEWHERE = new NetworkPlayer(STEVE, "Steve", "survival", Instant.now());

    private final NetworkService network = mock(NetworkService.class);
    private final PlayerDirectory directory = mock(PlayerDirectory.class);
    private final ServiceRegistry services = mock(ServiceRegistry.class);
    private final TaskScheduler scheduler = new ImmediateScheduler();
    private final ActionExecutor executor = new ActionExecutor(new ActionRegistry(), mock(AuditService.class), Logger.getAnonymousLogger());
    private final Player staff = mock(Player.class);
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(STAFF)).thenReturn(staff);
        when(network.serverName()).thenReturn("lobby");
        when(network.servers()).thenReturn(List.of(server("lobby", true), server("survival", true), server("creative", false)));
        when(network.player("Steve")).thenReturn(Optional.of(ELSEWHERE));
        when(network.locate(anyString())).thenAnswer(call -> CompletableFuture.completedFuture(network.player(call.<String>getArgument(0))));
        when(network.sendTo(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        when(network.connect(any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        when(network.connectOther(any(), any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        when(network.bring(any(), any())).thenReturn(CompletableFuture.completedFuture(true));
        when(services.get(PlayerDirectory.class)).thenReturn(Optional.of(directory));
        when(directory.findById(any())).thenReturn(CompletableFuture.completedFuture(Optional.empty()));
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void someoneVanishedIsNotFoundByStaffWhoCannotSeeThem() {
        when(network.vanished(STEVE)).thenReturn(true);

        assertEquals("network.action.player-not-found", failure(new NetworkActions.Goto(network, scheduler), "Steve", false));
        assertEquals("network.action.player-not-found", failure(new NetworkActions.Bring(network, scheduler, services, executor), "Steve", false));
        assertEquals("network.action.player-not-found", failure(new NetworkActions.Send(network, scheduler, services, executor),
                new NetworkActions.SendInput("Steve", "lobby"), false));
        verify(network, never()).sendTo(any(), any(), any());
        verify(network, never()).bring(any(), any());
        verify(network, never()).connectOther(any(), any(), any());

        assertInstanceOf(ActionResult.Success.class, run(new NetworkActions.Goto(network, scheduler), "Steve", true));
    }

    @Test
    void vanishedStaffCanStillSendThemselves() {
        when(network.vanished(STAFF)).thenReturn(true);
        when(network.player("Admin")).thenReturn(Optional.of(new NetworkPlayer(STAFF, "Admin", "lobby", Instant.now())));

        assertInstanceOf(ActionResult.Success.class, run(new NetworkActions.Send(network, scheduler, services, executor),
                new NetworkActions.SendInput("Admin", "survival"), false));
    }

    @Test
    void whoJustChangedServersIsLookedForWhereTheyAreNow() {
        when(network.player("Steve")).thenReturn(Optional.empty());
        doReturn(CompletableFuture.completedFuture(Optional.of(ELSEWHERE))).when(network).locate("Steve");

        run(new NetworkActions.Goto(network, scheduler), "Steve", false);
        verify(network).sendTo(staff, "survival", new NetworkService.ArrivalTarget.ToPlayer(STEVE));
        run(new NetworkActions.Bring(network, scheduler, services, executor), "Steve", false);
        verify(network).bring(staff, ELSEWHERE);
        run(new NetworkActions.Send(network, scheduler, services, executor), new NetworkActions.SendInput("Steve", "lobby"), false);
        verify(network).connectOther(staff, "Steve", "lobby");
    }

    /** The proxy moves players without the database. */
    @Test
    void withoutTheDatabaseTheLastKnownServerCounts() {
        doReturn(CompletableFuture.failedFuture(new IllegalStateException("no answer"))).when(network).locate("Steve");

        run(new NetworkActions.Goto(network, scheduler), "Steve", false);

        verify(network).sendTo(staff, "survival", new NetworkService.ArrivalTarget.ToPlayer(STEVE));
    }

    /** Before the action the guards only had a nick nobody knew: its player had joined a moment ago. */
    @Test
    void theGuardsAreAskedAboutWhoWasOnlyFoundNow() {
        when(network.player("Nicky")).thenReturn(Optional.empty());
        doReturn(CompletableFuture.completedFuture(Optional.of(new NetworkPlayer(STEVE, "Nicky", "survival", Instant.now()))))
                .when(network).locate("Nicky");
        executor.addGuard((context, id, target) -> STEVE.equals(target.playerId())
                ? Optional.of(ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.refused.higher"), "Nicky"))
                : Optional.empty());

        assertEquals("ranks.refused.higher", failure(new NetworkActions.Bring(network, scheduler, services, executor), "Nicky", false));
        assertEquals("ranks.refused.higher", failure(new NetworkActions.Send(network, scheduler, services, executor),
                new NetworkActions.SendInput("Nicky", "lobby"), false));
        verify(network, never()).bring(any(), any());
        verify(network, never()).connectOther(any(), any(), any());
    }

    @Test
    void theProxyIsAskedForTheRealNameOfANickedPlayer() {
        when(network.player("Nicky")).thenReturn(Optional.of(new NetworkPlayer(STEVE, "Nicky", "survival", Instant.now())));
        when(directory.findById(STEVE)).thenReturn(CompletableFuture.completedFuture(Optional.of(new PlayerRef(STEVE, "Steve"))));

        run(new NetworkActions.Send(network, scheduler, services, executor), new NetworkActions.SendInput("Nicky", "lobby"), false);
        verify(network).connectOther(staff, "Steve", "lobby");

        run(new NetworkActions.Bring(network, scheduler, services, executor), "Nicky", false);
        ArgumentCaptor<NetworkPlayer> brought = ArgumentCaptor.forClass(NetworkPlayer.class);
        verify(network).bring(any(), brought.capture());
        assertEquals("Steve", brought.getValue().name());
    }

    @Test
    void aServerThatIsDownIsNotADestination() {
        assertEquals("network.action.server-offline", failure(new NetworkActions.Send(network, scheduler, services, executor),
                new NetworkActions.SendInput("Steve", "Creative"), true));
        assertEquals("network.action.server-offline", failure(new NetworkActions.Connect(network, scheduler), "creative", true));
        verify(network, never()).connectOther(any(), any(), any());
        verify(network, never()).connect(any(), any());
    }

    @Test
    void bringingSomeoneWhoJustLeftThisServerDoesNotBlameTheProxy() {
        when(network.player("Steve")).thenReturn(Optional.of(new NetworkPlayer(STEVE, "Steve", "lobby", Instant.now())));
        when(network.bring(any(), any())).thenReturn(CompletableFuture.completedFuture(false));

        assertEquals("network.action.player-not-found", failure(new NetworkActions.Bring(network, scheduler, services, executor), "Steve", true));
    }

    @Test
    void anAlertWithOldColourCodesReachesEveryoneInTheirLanguage() {
        Player german = mock(Player.class);
        Player english = mock(Player.class);
        when(german.locale()).thenReturn(Locale.GERMANY);
        when(english.locale()).thenReturn(Locale.US);
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        bukkit.when(Bukkit::getOnlinePlayers).thenReturn(List.of(german, english));
        bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
        NetworkActions.Alert alert = new NetworkActions.Alert(network, RealMessages.load("en_US"), scheduler);

        LocaleScope.run("de_DE", () -> alert.deliver("\u00a7cRestart soon"));

        assertEquals("[Alarm] Restart soon", received(german));
        assertEquals("[Alert] Restart soon", received(english));
        ArgumentCaptor<Component> log = ArgumentCaptor.forClass(Component.class);
        verify(console).sendMessage(log.capture());
        assertEquals("[Alert] Restart soon", plain(log.getValue()));
    }

    private static String received(Player player) {
        ArgumentCaptor<Component> sent = ArgumentCaptor.forClass(Component.class);
        verify(player).sendMessage(sent.capture());
        return plain(sent.getValue());
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    private static NetworkServer server(String name, boolean online) {
        return new NetworkServer(name, true, online, 0, 20, 20, "2.0.0", Instant.now());
    }

    private static <I, R> String failure(Action<I, R> action, I input, boolean seesVanished) {
        return assertInstanceOf(ActionResult.Failure.class, run(action, input, seesVanished)).messageKey().value();
    }

    private static <I, R> ActionResult<R> run(Action<I, R> action, I input, boolean seesVanished) {
        Actor actor = Actor.player(STAFF, "Admin", node -> seesVanished && node.equals(NetworkVisibility.SEE_VANISHED));
        return action.execute(new ActionContext(actor, Source.COMMAND), input).join();
    }
}
