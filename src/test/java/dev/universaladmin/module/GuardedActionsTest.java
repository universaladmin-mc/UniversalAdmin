package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mockStatic;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionGuard;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.players.PlayersModule;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import dev.universaladmin.permission.PermissionEvaluator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/**
 * Which actions of the built-in modules an {@link ActionGuard} has a say in.
 * A new action against a player is covered by naming the player as its
 * target; one that is not has to be listed here.
 */
class GuardedActionsTest {

    private static final UUID PLAYER = BuiltInModules.PLAYER;
    private static final String NAME = BuiltInModules.PLAYER_NAME;

    /** Done to the server, a world, everybody at once or the one who does it. */
    private static final Set<String> NOT_AGAINST_A_PLAYER = Set.of(
            "alerts.choose",
            "chat.clear", "chat.lock", "chat.protection.change", "chat.protection.word-add", "chat.protection.word-remove",
            "chat.slowmode", "chat.staff.message", "chat.staff.toggle", "chat.unlock",
            "moderation.godmode", "moderation.import", "moderation.no-collision", "moderation.staffmode.enter",
            "moderation.staffmode.exit", "moderation.vanish",
            "network.alert", "network.connect", "network.goto",
            "performance.clear-entities", "performance.teleport",
            "reports.assign", "reports.claim", "reports.comment", "reports.reject", "reports.release", "reports.resolve", "reports.teleport",
            "schedule.create", "schedule.delete", "schedule.disable", "schedule.edit", "schedule.enable", "schedule.postpone",
            "schedule.run", "schedule.skip",
            "server.broadcast.actionbar", "server.broadcast.message", "server.broadcast.title",
            "server.maintenance.allowed-players", "server.maintenance.disable", "server.maintenance.enable",
            "server.maintenance.network.allowed-players", "server.maintenance.network.disable", "server.maintenance.network.enable",
            "server.restart", "server.restart.cancel", "server.restart.in", "server.shutdown", "server.shutdown.cancel", "server.shutdown.in",
            "settings.set",
            "whitelist.disable", "whitelist.enable", "whitelist.network.disable", "whitelist.network.enable",
            "worlds.border.center", "worlds.border.damage", "worlds.border.size", "worlds.border.warning",
            "worlds.difficulty.set", "worlds.gamerule.set", "worlds.spawn.set", "worlds.teleport-to-spawn",
            "worlds.time.set", "worlds.weather.set");

    /** About a player, but open to everybody who has the permission - or asked somewhere else. */
    private static final Set<String> NOT_ASKED_ABOUT = Set.of(
            "players.get-profile",      // reads what the menus show anyway
            "reports.create",           // everybody may report anybody
            "backups.teleport",         // going to where it was taken
            "players.teleport",         // going there; the other kinds are asked, see below
            "players.inventory.edit",   // PlayerItemsPageTest
            "players.enderchest.edit",  // PlayerItemsPageTest
            "moderation.notes.remove"); // NoteActionsTest

    @TempDir
    private Path dataFolder;
    private BuiltInModules modules;
    private ActionRegistry actions;
    private ActionExecutor executor;
    private UniversalAdmin platform;

    @BeforeEach
    void platform() {
        modules = new BuiltInModules(dataFolder);
        actions = modules.actions();
        executor = modules.executor();
        platform = modules.platform();
    }

    @Test
    void everyActionAgainstAPlayerIsGuarded() throws ReflectiveOperationException, IOException {
        Set<String> without = new TreeSet<>();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            modules.enable(bukkit);
            for (ActionDefinition<?, ?> definition : actions.all()) {
                Optional<ActionTarget> affected = BuiltInModules.affected(definition);
                if (affected.isEmpty()) {
                    without.add(definition.id().key().name());
                    continue;
                }
                ActionTarget player = affected.get();
                assertEquals(ActionTarget.PLAYER_TYPE, player.type(), definition.id().toString());
                assertTrue(PLAYER.equals(player.playerId()) || NAME.equals(player.displayName()), definition.id().toString());
            }
        }

        Set<String> expected = new TreeSet<>(NOT_AGAINST_A_PLAYER);
        expected.addAll(NOT_ASKED_ABOUT);
        assertEquals(expected, without);
    }

    /** The kinds differ in whom they move. */
    @Test
    void goingToSomebodyIsNotDoneToThem() {
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            new PlayersModule().onEnable(ModuleContext.of(new PlayersModule().descriptor().id(), platform));
            for (TeleportKind kind : TeleportKind.values()) {
                Optional<ActionTarget> affected = actions.<TeleportInput, Object>get(PlayerActionIds.TELEPORT).orElseThrow()
                        .affected().apply(new TeleportInput(kind, PLAYER, UUID.randomUUID(), "world", 0, 0, 0));
                assertEquals(kind != TeleportKind.ADMIN_TO_PLAYER, affected.isPresent(), kind.name());
            }
        }
    }

    /** Extensions start after the modules whose actions they guard, and can stop before them. */
    @Test
    void aGuardCountsFromItsRegistrationUntilItsModuleStops() {
        ActionTarget owner = ActionTarget.player(PLAYER, NAME);
        ActionContext helper = new ActionContext(
                Actor.player(UUID.randomUUID(), "Helper", PermissionEvaluator.allowAll()), Source.COMMAND);
        ModuleContext extension = ModuleContext.of(ModuleId.of("ranks", "ranks"), platform);

        assertEquals(Optional.empty(), executor.objection(helper, PlayerActionIds.HEAL, owner));

        extension.registerGuard((context, action, player) -> Optional.of(
                ValidationError.of(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.too-high"))));
        assertInstanceOf(ActionResult.Failure.class, executor.objection(helper, PlayerActionIds.HEAL, owner).orElseThrow());

        extension.resources().closeAll(Logger.getAnonymousLogger());
        assertEquals(Optional.empty(), executor.objection(helper, PlayerActionIds.HEAL, owner));
    }
}
