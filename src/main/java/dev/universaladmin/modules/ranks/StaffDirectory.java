package dev.universaladmin.modules.ranks;

import dev.universaladmin.network.NetworkMessage;
import dev.universaladmin.network.NetworkService;
import dev.universaladmin.network.ScopeKeys;
import java.time.Clock;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Who is what, also while they are offline: a permission can only be asked of
 * somebody who is online, so every server writes down what it saw
 * ({@code ua_staff_ranks}) and keeps all of it in memory, where the
 * {@link RankGuard} answers from. Operators are the exception - the server
 * itself knows those at any time.
 *
 * <p>In a network the highest rank on any server counts for the one something
 * is done to: a ban reaches every server, so it must not be issued on the one
 * where the owner happens to have no rank.
 */
public final class StaffDirectory {

    /** Something about a player changed on one server - the others read them again. */
    static final String NETWORK_TOPIC = "core:ranks";
    private static final String FORGOTTEN = "forgotten";

    private final StaffRepository repository;
    private final ServerStaff server;
    private final NetworkService network;
    private final Clock clock;
    private final Logger logger;

    /** Player - server - what that server saw. */
    private final Map<UUID, Map<String, StaffRecord>> known = new ConcurrentHashMap<>();
    private final Set<UUID> unsaved = ConcurrentHashMap.newKeySet();
    /** One write after the other, or an older one could win. */
    private CompletableFuture<?> writes = CompletableFuture.completedFuture(null);
    private boolean loading;
    private volatile boolean loaded;

    StaffDirectory(StaffRepository repository, ServerStaff server, NetworkService network, Clock clock, Logger logger) {
        this.repository = repository;
        this.server = server;
        this.network = network;
        this.clock = clock;
        this.logger = logger;
    }

    /** One member of the staff, with what each server knows; {@link #standing} is what counts of it. */
    public record Member(UUID playerId, String name, Standing standing, List<StaffRecord> records) {
    }

    /** Somebody whose rank makes them less than an owner, though they are {@code power} as well. */
    public record HeldDown(Member member, Standing power) {
    }

    /** How much of what is written down about somebody is older than what this server can say about them. */
    public enum Outdated {
        NOTHING, OTHER_SERVERS, EVERYTHING
    }

    /** Reads everything once at the start, and in a network again and again what the other servers wrote. */
    synchronized void load() {
        if (loading) {
            return;
        }
        loading = true;
        repository.findAll().whenComplete((records, error) -> {
            synchronized (this) {
                loading = false;
                if (error != null) {
                    logger.log(Level.WARNING, "Could not read the staff ranks - trying again", error);
                    return;
                }
                replace(records);
                loaded = true;
            }
        });
    }

    /** What this server saw itself is newer in memory than what was read a moment ago. */
    private void replace(List<StaffRecord> records) {
        Map<UUID, List<StaffRecord>> read = new HashMap<>();
        records.forEach(entry -> read.computeIfAbsent(entry.playerId(), id -> new ArrayList<>()).add(entry));
        Set<UUID> players = new HashSet<>(known.keySet());
        players.addAll(read.keySet());
        players.forEach(player -> replace(player, read.getOrDefault(player, List.of()), !loaded));
    }

    private void replace(UUID player, List<StaffRecord> read, boolean ownToo) {
        Map<String, StaffRecord> records = new HashMap<>();
        read.forEach(entry -> records.put(entry.server(), entry));
        if (!ownToo) {
            records.remove(here());
            own(player).ifPresent(own -> records.put(own.server(), own));
        }
        put(player, records);
    }

    private void put(UUID player, Map<String, StaffRecord> records) {
        if (records.isEmpty()) {
            known.remove(player);
        } else {
            known.put(player, Map.copyOf(records));
        }
    }

    /** Whether {@link #standing} can be relied on for {@code player} - for a moment after the start it cannot. */
    public boolean certain(UUID player) {
        return loaded || !network.enabled() && server.online(player).isPresent();
    }

    boolean loaded() {
        return loaded;
    }

    /**
     * What {@code player} is for everybody who wants to do something to them:
     * of all that is known, on every server, what {@linkplain Standing#WEIGHT
     * counts}. What is written down counts for somebody online here, too,
     * until the {@link StaffTracker} has seen twice that it is over - their
     * permission plugin may just be late.
     */
    public Standing standing(UUID player) {
        Standing counts = seenNow(player);
        for (StaffRecord entry : records(player)) {
            // Who is an operator here the server knows better than the table.
            if (entry.standing() != Standing.OPERATOR || !entry.server().equals(here())) {
                counts = Standing.counting(counts, entry.standing());
            }
        }
        return counts;
    }

    /**
     * What is written down about {@code player}, without asking the server -
     * a few seconds behind what they have right now, but for any thread.
     */
    Standing recorded(UUID player) {
        return records(player).stream().map(StaffRecord::standing).reduce(Standing.NONE, Standing::counting);
    }

    private Collection<StaffRecord> records(UUID player) {
        return known.getOrDefault(player, Map.of()).values();
    }

    /** What this server can say about {@code player} without looking anything up: of somebody offline only whether they are an operator. */
    private Standing seenNow(UUID player) {
        return server.online(player).orElseGet(() -> server.operator(player) ? Standing.OPERATOR : Standing.NONE);
    }

    /** What {@code player} is on this server alone: what counts for somebody who wants to do something here. */
    public Standing standingHere(UUID player) {
        Optional<Standing> online = server.online(player);
        if (online.isPresent()) {
            return online.get();
        }
        Optional<Standing> stored = own(player).map(StaffRecord::standing).filter(standing -> standing != Standing.OPERATOR);
        return stored.orElseGet(() -> server.operator(player) ? Standing.OPERATOR : Standing.NONE);
    }

    /** Whether nobody on this server is above {@code player} - see {@link dev.universaladmin.permission.TopStaff}. */
    boolean top(UUID player) {
        return standingHere(player).level() >= Standing.OPERATOR.level();
    }

    /** The member of the staff called {@code name}, for the few places that know nothing but a name. */
    Optional<UUID> byName(String name) {
        return known.values().stream().flatMap(records -> records.values().stream())
                .filter(entry -> entry.name().equalsIgnoreCase(name))
                .map(StaffRecord::playerId).findFirst();
    }

    /** Everybody with a standing, highest first. */
    public List<Member> members() {
        List<Member> members = new ArrayList<>();
        known.forEach((player, records) -> {
            List<StaffRecord> sorted = records.values().stream()
                    .sorted(Comparator.comparing(StaffRecord::standing, Standing.WEIGHT).reversed()
                            .thenComparing(StaffRecord::server)).toList();
            StaffRecord counting = sorted.get(0);
            members.add(new Member(player, counting.name(), counting.standing(), sorted));
        });
        members.sort(Comparator.comparingInt((Member member) -> member.standing().level()).reversed()
                .thenComparing(member -> member.name().toLowerCase(Locale.ROOT)));
        return members;
    }

    /**
     * Operators and holders of {@code *} who count as less than an owner
     * because of a rank - often an owner whose group inherits the one of the
     * admins.
     */
    public List<HeldDown> heldDown() {
        List<HeldDown> found = new ArrayList<>();
        for (Member member : members()) {
            if (member.standing().ranked() && member.standing() != Standing.OWNER) {
                server.power(member.playerId())
                        .or(() -> member.records().stream().map(StaffRecord::standing).filter(standing -> !standing.ranked()).findFirst())
                        .ifPresent(power -> found.add(new HeldDown(member, power)));
            }
        }
        return found;
    }

    /** Whether there are ranks, but nobody is known to be an owner. */
    public boolean ownerless() {
        List<Member> members = members();
        return members.stream().anyMatch(member -> member.standing().ranked())
                && members.stream().noneMatch(member -> member.standing() == Standing.OWNER);
    }

    /** What {@link #forget} would strike off: only what counts more than what this server sees itself. */
    public Outdated outdated(UUID player) {
        Standing now = seenNow(player);
        boolean lostHere = server.online(player).isEmpty() && own(player).filter(entry -> entry.standing().outweighs(now)).isPresent();
        if (now == Standing.NONE || lostHere) {
            return records(player).isEmpty() ? Outdated.NOTHING : Outdated.EVERYTHING;
        }
        return records(player).stream().anyMatch(entry -> !entry.server().equals(here()) && entry.standing().outweighs(now))
                ? Outdated.OTHER_SERVERS : Outdated.NOTHING;
    }

    Optional<StaffRecord> own(UUID player) {
        return Optional.ofNullable(known.getOrDefault(player, Map.of()).get(here()));
    }

    /**
     * Writes down what {@code player} is here. {@code confirm} renews the time
     * of an entry that is still right.
     */
    synchronized void saw(UUID player, String name, Standing standing, boolean confirm) {
        Optional<StaffRecord> own = own(player);
        if (standing == Standing.NONE) {
            own.ifPresent(entry -> change(player, null, true));
            return;
        }
        boolean changed = own.isEmpty() || own.get().standing() != standing;
        if (!changed && !confirm && own.get().name().equals(name)) {
            return;
        }
        Instant now = clock.instant();
        change(player, new StaffRecord(player, here(), name, standing, changed ? now : own.get().knownSince(), now), changed);
    }

    private void change(UUID player, StaffRecord own, boolean announce) {
        Map<String, StaffRecord> records = new HashMap<>(known.getOrDefault(player, Map.of()));
        records.remove(here());
        if (own != null) {
            records.put(own.server(), own);
        }
        put(player, records);
        String server = here();
        write(player, () -> own == null ? repository.delete(player, server) : repository.save(own),
                announce ? Map.of("player", player.toString()) : null);
    }

    /** Offline operators: written down for the other servers and the list, and struck off when they are none any more. */
    synchronized void sawOperators(Map<UUID, String> operators, Collection<UUID> online, boolean confirm) {
        operators.forEach((player, name) -> {
            boolean ranked = own(player).filter(entry -> entry.standing() != Standing.OPERATOR).isPresent();
            if (!online.contains(player) && !ranked) {
                saw(player, name, Standing.OPERATOR, confirm);
            }
        });
        for (UUID player : List.copyOf(known.keySet())) {
            boolean operator = own(player).filter(entry -> entry.standing() == Standing.OPERATOR).isPresent();
            if (operator && !operators.containsKey(player) && !online.contains(player)) {
                saw(player, "", Standing.NONE, false);
            }
        }
    }

    /** Strikes {@code player} off on every server; whichever sees them with a rank writes it down again. */
    public synchronized CompletableFuture<?> forget(UUID player, Outdated outdated) {
        Map<String, String> message = Map.of("player", player.toString(), FORGOTTEN, "true");
        String here = here();
        return switch (outdated) {
            case NOTHING -> CompletableFuture.completedFuture(null);
            case EVERYTHING -> write(player, () -> repository.deleteAll(player).thenRun(() -> known.remove(player)), message);
            case OTHER_SERVERS -> write(player, () -> repository.deleteOthers(player, here).thenRun(() -> known.computeIfPresent(player,
                    (id, records) -> records.containsKey(here) ? Map.of(here, records.get(here)) : null)), message);
        };
    }

    /** @param message what the other servers are told once it is in the database, {@code null} for nothing */
    private CompletableFuture<?> write(UUID player, Supplier<CompletableFuture<Void>> write, Map<String, String> message) {
        CompletableFuture<?> written = writes.handle((ignored, error) -> null).thenCompose(ignored -> write.get());
        writes = written;
        return written.whenComplete((ignored, error) -> {
            if (error != null) {
                unsaved.add(player);
                logger.log(Level.WARNING, "Could not save the rank of " + player + " - trying again", error);
            } else if (message != null) {
                network.publish(NETWORK_TOPIC, message);
            }
        });
    }

    /** Writes again what could not be written. */
    synchronized void retry() {
        for (UUID player : List.copyOf(unsaved)) {
            unsaved.remove(player);
            change(player, own(player).orElse(null), true);
        }
    }

    /** Another server saw or forgot somebody. */
    void onNetworkChange(NetworkMessage message) {
        UUID player;
        try {
            player = UUID.fromString(message.get("player", ""));
        } catch (IllegalArgumentException e) {
            return;
        }
        boolean forgotten = Boolean.parseBoolean(message.get(FORGOTTEN, "false"));
        repository.findByPlayer(player).whenComplete((records, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not read the rank of " + player, error);
                return;
            }
            synchronized (this) {
                replace(player, records, forgotten);
            }
        });
    }

    private String here() {
        return ScopeKeys.server(network);
    }
}
