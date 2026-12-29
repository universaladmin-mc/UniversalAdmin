package dev.universaladmin.core;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;

import dev.universaladmin.action.Actor;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.command.ConsoleCommandSender;
import org.bukkit.entity.Player;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * A server with one player who plays under a nick, for tests of who gets to
 * know that: Juniper_V is Thistle, Aide may not see the names behind nicks and
 * Lead may. As on a real one, the server finds the player by the name they
 * joined with, and by the nick only after a respawn.
 */
public final class NickedPlayer implements AutoCloseable {

    public static final String REAL = "Juniper_V";
    public static final String NICK = "Thistle";

    public final UUID id = UUID.randomUUID();
    public final Player player = person(id, NICK);
    /** May not see the names behind nicks. */
    public final Player aide = person(UUID.randomUUID(), "Aide");
    /** May. */
    public final Player lead = person(UUID.randomUUID(), "Lead");
    public final ServiceRegistry services = new ServiceRegistry();
    public final MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class);
    public final UniversalAdmin platform = mock(UniversalAdmin.class);

    private final Nicks nicks = mock(Nicks.class, Mockito.CALLS_REAL_METHODS);
    private final Set<String> names = new HashSet<>(Set.of(REAL.toLowerCase(Locale.ROOT)));
    private boolean online = true;

    public NickedPlayer() {
        Nicks.Nick nick = new Nicks.Nick(id, NICK, REAL, null, null);
        lenient().when(nicks.nick(any())).thenAnswer(call -> online && id.equals(call.getArgument(0)) ? Optional.of(nick) : Optional.empty());
        lenient().when(nicks.byName(any())).thenAnswer(call ->
                online && NICK.equalsIgnoreCase(call.getArgument(0)) ? Optional.of(nick) : Optional.empty());
        lenient().when(nicks.kept(any())).thenAnswer(call -> id.equals(call.getArgument(0)) ? Optional.of(nick) : Optional.empty());
        lenient().when(nicks.keptByName(any())).thenAnswer(call ->
                NICK.equalsIgnoreCase(call.getArgument(0)) ? Optional.of(nick) : Optional.empty());
        lenient().when(nicks.active()).thenAnswer(call -> online ? List.of(nick) : List.of());
        lenient().when(nicks.allKept()).thenReturn(List.of(nick));
        services.register(Nicks.class, nicks);
        NetworkService network = mock(NetworkService.class);
        lenient().when(platform.services()).thenReturn(services);
        lenient().when(platform.network()).thenReturn(network);
        lenient().when(lead.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(true);
        Stream.of(aide, lead, player).forEach(one -> lenient().when(one.canSee(any(Player.class))).thenReturn(true));
        bukkit.when(() -> Bukkit.getPlayer(any(UUID.class))).thenAnswer(call -> here()
                .filter(one -> Objects.equals(one.getUniqueId(), call.getArgument(0))).findFirst().orElse(null));
        bukkit.when(() -> Bukkit.getPlayerExact(anyString())).thenAnswer(call -> here()
                .filter(one -> one == player ? names.contains(call.<String>getArgument(0).toLowerCase(Locale.ROOT))
                        : one.getName().equalsIgnoreCase(call.getArgument(0))).findFirst().orElse(null));
        ConsoleCommandSender console = mock(ConsoleCommandSender.class);
        bukkit.when(Bukkit::getConsoleSender).thenReturn(console);
        bukkit.when(Bukkit::getOnlinePlayers).thenAnswer(call -> here().toList());
        UniversalAdminProvider.register(platform);
    }

    private static Player person(UUID id, String name) {
        Player person = mock(Player.class);
        lenient().when(person.getUniqueId()).thenReturn(id);
        lenient().when(person.getName()).thenReturn(name);
        lenient().when(person.isOnline()).thenReturn(true);
        lenient().when(person.locale()).thenReturn(Locale.US);
        return person;
    }

    private Stream<Player> here() {
        return Stream.of(aide, lead, player).filter(one -> online || one != player);
    }

    /** They are gone, and will have the nick again when they come back. */
    public NickedPlayer left() {
        online = false;
        return this;
    }

    /** After that Paper knows them by the nick, too. */
    public NickedPlayer respawned() {
        names.add(NICK.toLowerCase(Locale.ROOT));
        return this;
    }

    public PlayerRef byRealName() {
        return new PlayerRef(id, REAL);
    }

    public PlayerRef byNick() {
        return new PlayerRef(id, NICK);
    }

    /** {@code who} as the actor of an action, with nothing but the permission this is about. */
    public Actor actor(Player who) {
        return Actor.player(who.getUniqueId(), who.getName(), node -> List.of(lead).contains(who) && node.equals(Nicks.SEE_REAL_NAME));
    }

    @Override
    public void close() {
        UniversalAdminProvider.unregister(platform);
        bukkit.close();
    }
}
