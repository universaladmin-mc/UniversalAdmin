package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionEventListener;
import dev.universaladmin.modules.moderation.importing.ImportSummary;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.MuteKind;
import dev.universaladmin.status.PlayerStatus;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.Predicate;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;
import org.bukkit.event.player.PlayerQuitEvent;

/**
 * {@link PlayerStatus} for displays, for the voice chat extension and for
 * the mute checks ({@link ModerationChatListener}, {@link MuteGuardListener}).
 * The toggles (vanish, staff mode, freeze, godmode) come straight from the
 * in-memory runtime states. The mutes of a player are loaded while they log
 * in ({@link #login}), so they are known from the first moment; mutes,
 * warnings and the punishment count are loaded on join and again after every
 * punishment issued or lifted here ({@link #onActionEvent}) or on another
 * server of the network ({@link #changed}), and once a minute
 * ({@link #refreshAll}). Reads come from immutable snapshots in a concurrent
 * map, so any thread may ask - the voice chat asks from its own.
 */
public final class ModerationPlayerStatus implements PlayerStatus, Listener, ActionEventListener {

    /** A login that took longer (a resource pack to accept comes in between) loads its mutes on join. */
    private static final Duration LONGEST_LOGIN = Duration.ofMinutes(10);

    private final PunishmentService punishments;
    private final VanishRuntimeState vanish;
    private final StaffModeState staffMode;
    private final FreezeRuntimeState freeze;
    private final GodmodeState godmode;
    private final StaffToolItems tools;
    private final StaffModeService staffModeService;
    private final SettingsService settings;
    private final Set<UUID> online = ConcurrentHashMap.newKeySet();
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    /** Loaded at login, until the player has joined - apart for the same reason as in {@link FreezeRuntimeState}. */
    private final Map<UUID, Login> joining = new ConcurrentHashMap<>();
    /** Numbers what is read from the database, so an older answer that arrives late never replaces a newer one. */
    private final AtomicLong reads = new AtomicLong();

    public ModerationPlayerStatus(PunishmentService punishments, VanishRuntimeState vanish, StaffModeState staffMode,
            FreezeRuntimeState freeze, GodmodeState godmode, StaffToolItems tools, StaffModeService staffModeService, SettingsService settings) {
        this.punishments = punishments;
        this.vanish = vanish;
        this.staffMode = staffMode;
        this.freeze = freeze;
        this.godmode = godmode;
        this.tools = tools;
        this.staffModeService = staffModeService;
        this.settings = settings;
    }

    @Override
    public boolean vanished(UUID playerId) {
        return vanish.isVanished(playerId);
    }

    @Override
    public boolean staffMode(UUID playerId) {
        return staffMode.isActive(playerId);
    }

    @Override
    public boolean ownInventory(Player player) {
        UUID id = player.getUniqueId();
        return !staffMode(id) && !staffModeService.isRecovering(id) && !tools.carriedBy(player);
    }

    @Override
    public boolean frozen(UUID playerId) {
        return freeze.isFrozen(playerId);
    }

    @Override
    public boolean godmode(UUID playerId) {
        return godmode.isEnabled(playerId);
    }

    @Override
    public Optional<Mute> mute(UUID playerId) {
        return mute(playerId, kind -> true);
    }

    @Override
    public Optional<Mute> chatMute(UUID playerId) {
        return mute(playerId, MuteKind::coversChat);
    }

    @Override
    public Optional<Mute> voiceMute(UUID playerId) {
        return mute(playerId, MuteKind::coversVoice);
    }

    @Override
    public boolean muteBlocksCommand(UUID playerId, String commandLine) {
        return chatMutePunishment(playerId).isPresent() && MuteGuardListener.blocksCommand(settings, commandLine);
    }

    @Override
    public boolean muteBlocksWriting(UUID playerId) {
        return MuteGuardListener.blocksWriting(settings) && chatMutePunishment(playerId).isPresent();
    }

    private Optional<Mute> mute(UUID playerId, Predicate<MuteKind> covers) {
        return inForce(playerId, covers).map(mute -> new Mute(mute.reason(), mute.expiresAt(), mute.muteKind()));
    }

    /** The punishment behind {@link #chatMute} - for {@link MuteGuardListener}, which must not ask the database on the main thread. */
    Optional<Punishment> chatMutePunishment(UUID playerId) {
        return inForce(playerId, MuteKind::coversChat);
    }

    /** Whether {@code playerId}'s mutes are in memory - otherwise {@link #chatMute} and the others know of none. */
    boolean loaded(UUID playerId) {
        return entries.containsKey(playerId);
    }

    private Optional<Punishment> inForce(UUID playerId, Predicate<MuteKind> covers) {
        Entry entry = entries.get(playerId);
        if (entry == null) {
            return Optional.empty();
        }
        Instant now = Instant.now();
        return PunishmentService.covering(entry.mutes().stream().filter(mute -> mute.isActiveAt(now)).toList(), covers);
    }

    @Override
    public int activeWarnings(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry == null ? 0 : entry.warnings();
    }

    @Override
    public int punishments(UUID playerId) {
        Entry entry = entries.get(playerId);
        return entry == null ? 0 : entry.total();
    }

    @Override
    public int vanishedOnline() {
        return (int) vanish.all().stream().filter(online::contains).count();
    }

    /** Starts tracking a player (also for players already online when the module enables). */
    public void track(UUID playerId) {
        online.add(playerId);
        refresh(playerId);
    }

    /** {@code playerId}'s mutes, loaded while they log in: known as soon as they are in, without waiting on the main thread. */
    void login(UUID playerId, List<Punishment> mutes) {
        joining.put(playerId, new Login(new Entry(mutes, 0, 0, reads.incrementAndGet()), Instant.now()));
    }

    /** Reloads every online player's punishment values - scheduled once a minute. */
    public void refreshAll() {
        Instant oldest = Instant.now().minus(LONGEST_LOGIN);
        joining.values().removeIf(login -> login.at().isBefore(oldest));
        online.forEach(this::refresh);
    }

    /**
     * {@code punishment} was issued or lifted, here or on another server of
     * the network. A mute counts from now on; the numbers are loaded again.
     */
    public void changed(Punishment punishment) {
        UUID id = punishment.targetId();
        if (punishment.isMute()) {
            long read = reads.incrementAndGet();
            joining.computeIfPresent(id, (key, login) -> new Login(login.entry().with(punishment, read), login.at()));
            entries.computeIfPresent(id, (key, known) -> known.with(punishment, read));
        }
        if (online.contains(id)) {
            refresh(id);
        }
    }

    void refresh(UUID playerId) {
        long read = reads.incrementAndGet();
        CompletableFuture<List<Punishment>> mutes = punishments.activeMutes(playerId);
        CompletableFuture<Integer> warnings = punishments.count(new PunishmentQuery(playerId, Set.of(PunishmentType.WARN), true, 1));
        CompletableFuture<Integer> total = punishments.count(new PunishmentQuery(playerId, null, null, 1));
        CompletableFuture.allOf(mutes, warnings, total).thenRun(() -> {
            if (online.contains(playerId)) {
                know(playerId, new Entry(mutes.join(), warnings.join(), total.join(), read));
            }
        });
    }

    private void know(UUID playerId, Entry loaded) {
        entries.merge(playerId, loaded, (known, next) -> next.read() > known.read() ? next : known);
    }

    /** First, so that whoever asks during the join gets the answer already. */
    @EventHandler(priority = EventPriority.LOWEST)
    public void onJoin(PlayerJoinEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        Login login = joining.remove(id);
        if (login != null) {
            know(id, login.entry());
        }
        track(id);
    }

    @EventHandler(priority = EventPriority.MONITOR)
    public void onQuit(PlayerQuitEvent event) {
        UUID id = event.getPlayer().getUniqueId();
        online.remove(id);
        entries.remove(id);
    }

    /**
     * The action pipeline and not the audit log: a mute counts whether or not
     * the server keeps a log, and whether or not the entry could be saved.
     */
    @Override
    public void onActionEvent(ActionEvent event) {
        if (!(event instanceof ActionEvent.Executed<?, ?> executed)) {
            return;
        }
        // Issuing returns the punishment, lifting the list of those lifted.
        switch (executed.result().value()) {
            case Punishment punishment -> changed(punishment);
            case List<?> list -> list.stream().filter(Punishment.class::isInstance).map(Punishment.class::cast).forEach(this::changed);
            case ImportSummary imported -> refreshAll();
            case null, default -> { }
        }
    }

    /** What was loaded while a player logged in, and when. */
    private record Login(Entry entry, Instant at) {
    }

    /**
     * @param mutes every mute in force at load time, newest first - read on any thread, never changed
     * @param read  number of the read it comes from
     */
    private record Entry(List<Punishment> mutes, int warnings, int total, long read) {

        Entry {
            mutes = List.copyOf(mutes);
        }

        /** The same with {@code mute} as it is now - added, or taken out if it was lifted. */
        Entry with(Punishment mute, long read) {
            List<Punishment> changed = new ArrayList<>();
            if (mute.active()) {
                changed.add(mute);
            }
            mutes.stream().filter(known -> known.id() != mute.id()).forEach(changed::add);
            return new Entry(changed, warnings, total, read);
        }
    }
}
