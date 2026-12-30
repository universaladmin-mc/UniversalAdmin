package dev.universaladmin.core;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Actor;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.status.Nicks;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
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
 * joined with, and by the nick only if something went wrong ({@link #respawned}).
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
    /** Paper's index of names. */
    private final Map<String, Player> names = new HashMap<>(Map.of(key(REAL), player, "aide", aide, "lead", lead));
    private boolean online = true;
    private boolean nicked = true;
    /** Somebody else with a nick, if any. */
    private Nicks.Nick other;

    public NickedPlayer() {
        Nicks.Nick nick = new Nicks.Nick(id, NICK, REAL, null, null);
        lenient().when(nicks.active()).thenAnswer(call -> Stream.of(nick, other).filter(one -> one == nick ? online && nicked : one != null).toList());
        lenient().when(nicks.allKept()).thenAnswer(call -> Stream.of(nick, other).filter(one -> one == nick ? nicked : one != null).toList());
        lenient().when(nicks.nick(any())).thenAnswer(call -> nicks.active().stream().filter(one -> one.playerId().equals(call.getArgument(0))).findFirst());
        lenient().when(nicks.kept(any())).thenAnswer(call -> nicks.allKept().stream().filter(one -> one.playerId().equals(call.getArgument(0))).findFirst());
        lenient().when(nicks.byName(any())).thenAnswer(call ->
                nicks.active().stream().filter(one -> one.name().equalsIgnoreCase(call.getArgument(0))).findFirst());
        lenient().when(nicks.keptByName(any())).thenAnswer(call ->
                nicks.allKept().stream().filter(one -> one.name().equalsIgnoreCase(call.getArgument(0))).findFirst());
        services.register(Nicks.class, nicks);
        NetworkService network = mock(NetworkService.class);
        lenient().when(platform.services()).thenReturn(services);
        lenient().when(platform.network()).thenReturn(network);
        lenient().when(lead.hasPermission(Nicks.SEE_REAL_NAME.value())).thenReturn(true);
        Stream.of(aide, lead, player).forEach(one -> lenient().when(one.canSee(any(Player.class))).thenReturn(true));
        bukkit.when(() -> Bukkit.getPlayer(any(UUID.class))).thenAnswer(call -> here()
                .filter(one -> Objects.equals(one.getUniqueId(), call.getArgument(0))).findFirst().orElse(null));
        bukkit.when(() -> Bukkit.getPlayerExact(anyString())).thenAnswer(call -> names.get(key(call.getArgument(0))));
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

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    private Stream<Player> here() {
        return Stream.of(aide, lead, player).filter(one -> online || one != player);
    }

    /** They are gone, and will have the nick again when they come back. */
    public NickedPlayer left() {
        online = false;
        when(player.isOnline()).thenReturn(false);
        names.remove(key(REAL));
        return this;
    }

    /**
     * Paper knows them by the nick, too, from now on - whatever becomes of
     * both: what a respawn did before 2.6, and does with the nicks of other
     * plugins.
     */
    public NickedPlayer respawned() {
        names.put(key(NICK), player);
        return this;
    }

    /** The nick has ended. */
    public NickedPlayer unnicked() {
        nicked = false;
        when(player.getName()).thenReturn(REAL);
        return this;
    }

    /** {@code who} is nicked as {@code name}, too. */
    public void isNow(Player who, String name) {
        other = new Nicks.Nick(who.getUniqueId(), name, who.getName(), null, null);
        when(who.getName()).thenReturn(name);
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
