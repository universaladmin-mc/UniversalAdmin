package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.module.BuiltInModules;
import dev.universaladmin.network.NetworkPlayer;
import dev.universaladmin.permission.PermissionEvaluator;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/**
 * Every action of every built-in module that is done to a player, run
 * through the pipeline: by somebody who may do everything but stands below
 * the player it is done to, and the other way round.
 */
class RanksPipelineTest {

    private final UUID actorId = UUID.randomUUID();
    private final ActionContext actor =
            new ActionContext(Actor.player(actorId, "Actor", PermissionEvaluator.allowAll()), Source.COMMAND);

    private static Player player(boolean operator, String... permissions) {
        Player player = mock(Player.class);
        when(player.isOp()).thenReturn(operator);
        when(player.hasPermission(anyString())).thenAnswer(call -> List.of(permissions).contains(call.<String>getArgument(0)));
        return player;
    }

    private interface Check {
        void run(ActionExecutor executor, ActionDefinition<Object, Object> definition, ActionTarget target)
                throws ReflectiveOperationException;
    }

    @SuppressWarnings("unchecked")
    private void forEveryAction(Path dataFolder, Player acting, Player other, Check check) throws ReflectiveOperationException, IOException {
        BuiltInModules modules = new BuiltInModules(dataFolder);
        int checked = 0;
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            modules.enable(bukkit);
            bukkit.when(() -> Bukkit.getPlayer(actorId)).thenReturn(acting);
            bukkit.when(() -> Bukkit.getPlayer(BuiltInModules.PLAYER)).thenReturn(other);
            // For moving somebody through the network, which knows only a name.
            when(modules.platform().network().player(BuiltInModules.PLAYER_NAME)).thenReturn(Optional.of(
                    new NetworkPlayer(BuiltInModules.PLAYER, BuiltInModules.PLAYER_NAME, "lobby", null)));
            for (ActionDefinition<?, ?> definition : modules.actions().all()) {
                Optional<ActionTarget> target = BuiltInModules.affected(definition);
                if (target.isPresent()) {
                    check.run(modules.executor(), (ActionDefinition<Object, Object>) definition, target.get());
                    checked++;
                }
            }
        }
        assertTrue(checked >= 40, "Only " + checked + " actions against a player");
    }

    private Check refusesWith(String key) {
        return (executor, definition, target) -> {
            ActionResult<Object> result = executor.<Object, Object>execute(definition.id(), actor, BuiltInModules.input(definition)).join();
            assertEquals(key, key(result), definition.id().toString());
        };
    }

    @Test
    void noActionReachesAHigherRank(@TempDir Path dataFolder) throws ReflectiveOperationException, IOException {
        forEveryAction(dataFolder, player(false, "uarank.helper"), player(false, "uarank.moderator"), refusesWith("ranks.refused.higher"));
    }

    @Test
    void noActionReachesAnOperator(@TempDir Path dataFolder) throws ReflectiveOperationException, IOException {
        forEveryAction(dataFolder, player(false), player(true), refusesWith("ranks.refused.operator"));
    }

    @Test
    void whoHasNoRankIsAsUnprotectedAsBefore(@TempDir Path dataFolder) throws ReflectiveOperationException, IOException {
        for (Player acting : List.of(player(false), player(true), player(false, "uarank.helper"))) {
            forEveryAction(dataFolder, acting, player(false), (executor, definition, target) ->
                    assertEquals(Optional.empty(), executor.objection(actor, definition.id(), target), definition.id().toString()));
        }
    }

    private static String key(ActionResult<?> result) {
        return result instanceof ActionResult.Failure<?> failure && failure.messageKey() != null
                ? failure.messageKey().value() : String.valueOf(result);
    }
}
