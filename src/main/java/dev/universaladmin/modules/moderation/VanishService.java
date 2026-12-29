package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.Actor;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.bukkit.PermissiblePermissionEvaluator;
import dev.universaladmin.settings.SettingsService;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Mob;
import org.bukkit.entity.Player;
import org.bukkit.metadata.FixedMetadataValue;
import org.bukkit.plugin.Plugin;

/**
 * Applies/reverses vanish visibility - every method that touches Bukkit
 * visibility APIs must run on the main thread (documented per-method, same
 * convention as {@link CollisionState#refresh}); persistence
 * ({@link VanishRepository}) is the only async half, used purely for
 * reconnect-restore, never consulted for the actual hide/show decision
 * (that's {@link VanishRuntimeState}, see its javadoc).
 */
public final class VanishService {

    private final VanishRepository repository;
    private final VanishRuntimeState runtimeState;
    private final VanishVisibilityPolicy policy;
    private final CollisionState collisionState;
    private final StaffModeState staffModeState;
    private final MessageService messages;
    private final SettingsService settings;
    private final Plugin plugin;
    /** The last write to {@link VanishRepository} - main thread only. */
    private CompletableFuture<?> lastWrite = CompletableFuture.completedFuture(null);

    public VanishService(
            VanishRepository repository, VanishRuntimeState runtimeState, VanishVisibilityPolicy policy,
            CollisionState collisionState, StaffModeState staffModeState, MessageService messages,
            SettingsService settings, Plugin plugin) {
        this.repository = repository;
        this.runtimeState = runtimeState;
        this.policy = policy;
        this.collisionState = collisionState;
        this.staffModeState = staffModeState;
        this.messages = messages;
        this.settings = settings;
        this.plugin = plugin;
    }

    public boolean isVanished(UUID playerId) {
        return runtimeState.isVanished(playerId);
    }

    /**
     * Toggles vanish for {@code player} via an explicit staff action:
     * applies visibility, persists the new state, and - unlike {@link
     * #apply}, which {@code VanishReconnectListener}/{@code StaffModeService}
     * also call for non-toggle reasons (reconnect-restore, staff-mode
     * auto-vanish) - is the only path that fires the optional fake
     * leave/join broadcast, since that's meant to react to a real toggle,
     * not every time visibility happens to get (re)synced. Main thread only.
     */
    public CompletableFuture<Boolean> toggle(Player player) {
        boolean newState = !runtimeState.isVanished(player.getUniqueId());
        apply(player, newState);
        if (newState && settings.get(ModerationSettings.VANISH_FAKE_LEAVE_ON_VANISH)) {
            broadcastFake(player, MessageKey.of("moderation.enforcement.fake-leave"));
        } else if (!newState && settings.get(ModerationSettings.VANISH_FAKE_JOIN_ON_UNVANISH)) {
            broadcastFake(player, MessageKey.of("moderation.enforcement.fake-join"));
        }
        // Their own decision from now on - staff mode leaves it alone when it ends.
        staffModeState.setAutoVanished(player.getUniqueId(), false);
        UUID id = player.getUniqueId();
        // One after the other: two toggles in a row must not overtake each other on the way to the database.
        CompletableFuture<Boolean> written = lastWrite.handle((ignored, error) -> null).thenCompose(ignored -> newState
                ? repository.save(VanishRecord.now(id)).thenApply(saved -> true)
                : repository.deleteById(id).thenApply(deleted -> false));
        lastWrite = written;
        return written;
    }

    /**
     * The metadata other plugins look for to tell that a player is vanished
     * (TAB, map plugins, chat plugins) - the convention vanish plugins share.
     */
    static final String VANISHED_METADATA = "vanished";

    /** Farther than any mob follows a player, in blocks. */
    private static final double MOB_RANGE = 128;

    /**
     * Hides {@code player} from every online viewer who may not see vanished
     * players and shows them to everyone who may - or, ending vanish, shows
     * them to everyone again. Main thread only.
     */
    public void apply(Player player, boolean vanished) {
        runtimeState.setVanished(player.getUniqueId(), vanished);
        if (vanished) {
            player.setMetadata(VANISHED_METADATA, new FixedMetadataValue(plugin, true));
            shakeOffMobs(player);
        } else {
            player.removeMetadata(VANISHED_METADATA, plugin);
        }
        // Changing this resets every viewer: hidden from all while vanished,
        // shown to all afterwards. Staff who may see vanished players then
        // need an explicit show - skipping them left them blind (#20).
        player.setVisibleByDefault(!vanished);
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (viewer.getUniqueId().equals(player.getUniqueId())) {
                continue;
            }
            if (vanished) {
                sync(viewer, player);
            } else {
                viewer.showPlayer(plugin, player);
                if (viewer.canSee(player)) {
                    viewer.listPlayer(player);
                }
            }
        }
        collisionState.refresh(player, vanished, staffModeState.isActive(player.getUniqueId())
                && settings.get(ModerationSettings.STAFFMODE_AUTO_NOCOLLISION));
    }

    /** Mobs already after {@code player} give up - {@link VanishEnforcementListener} only keeps new ones from starting. */
    private static void shakeOffMobs(Player player) {
        for (Entity entity : player.getNearbyEntities(MOB_RANGE, MOB_RANGE, MOB_RANGE)) {
            if (entity instanceof Mob mob && player.equals(mob.getTarget())) {
                mob.setTarget(null);
            }
        }
    }

    /** Shows every currently-vanished online player to {@code viewer}, if they may see them. Main thread only. */
    public void revealAllTo(Player viewer) {
        for (UUID vanishedId : runtimeState.all()) {
            Player vanishedPlayer = Bukkit.getPlayer(vanishedId);
            if (vanishedPlayer != null && !vanishedPlayer.getUniqueId().equals(viewer.getUniqueId())) {
                sync(viewer, vanishedPlayer);
            }
        }
    }

    /**
     * Brings every viewer in line with who may see vanished players now - so
     * a permission given or taken away (LuckPerms, a rank change) counts
     * without rejoining. Runs every two seconds; main thread only.
     */
    public void refreshViewers() {
        for (UUID vanishedId : runtimeState.all()) {
            Player vanishedPlayer = Bukkit.getPlayer(vanishedId);
            if (vanishedPlayer == null) {
                continue;
            }
            for (Player viewer : Bukkit.getOnlinePlayers()) {
                if (!viewer.getUniqueId().equals(vanishedId)) {
                    sync(viewer, vanishedPlayer);
                }
            }
        }
    }

    /** Shows or hides one vanished player to one viewer as the policy says, if it is not that way already. */
    private void sync(Player viewer, Player vanishedPlayer) {
        boolean allowed = canSee(viewer, vanishedPlayer);
        boolean sees = viewer.canSee(vanishedPlayer);
        if (allowed && !sees) {
            viewer.showPlayer(plugin, vanishedPlayer);
            // Another plugin may still hide them - listing a hidden player throws.
            if (viewer.canSee(vanishedPlayer)) {
                viewer.listPlayer(vanishedPlayer);
            }
        } else if (!allowed && sees) {
            viewer.hidePlayer(plugin, vanishedPlayer);
            viewer.unlistPlayer(vanishedPlayer);
        }
    }

    /**
     * Clears the runtime (online-only) flag - called on quit, since a
     * disconnected player is trivially "not currently vanished". Bukkit keeps
     * a player's metadata after they leave, so it goes too.
     */
    public void clearRuntimeState(Player player) {
        runtimeState.setVanished(player.getUniqueId(), false);
        player.removeMetadata(VANISHED_METADATA, plugin);
    }

    public CompletableFuture<Boolean> hasPersistedVanish(UUID playerId) {
        return repository.findById(playerId).thenApply(Optional::isPresent);
    }

    public boolean restoreOnReconnectEnabled() {
        return settings.get(ModerationSettings.VANISH_RESTORE_ON_RECONNECT);
    }

    public boolean hideJoinMessageEnabled() {
        return settings.get(ModerationSettings.VANISH_HIDE_JOIN_MESSAGE);
    }

    public boolean hideQuitMessageEnabled() {
        return settings.get(ModerationSettings.VANISH_HIDE_QUIT_MESSAGE);
    }

    private boolean canSee(Player viewer, Player vanishedPlayer) {
        Actor viewerActor = Actor.player(viewer.getUniqueId(), PlayerNames.real(viewer), new PermissiblePermissionEvaluator(viewer));
        return policy.canSee(viewerActor, vanishedPlayer.getUniqueId(), VanishLevel.STANDARD);
    }

    private void broadcastFake(Player player, MessageKey key) {
        String name = player.getName();
        for (Player viewer : Bukkit.getOnlinePlayers()) {
            if (!viewer.getUniqueId().equals(player.getUniqueId()) && !viewer.hasPermission(ModerationPermissions.BYPASS_VANISH.value())) {
                viewer.sendMessage(ComponentMessages.render(messages.get(viewer, key, name)));
            }
        }
    }
}
