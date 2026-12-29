package dev.universaladmin.modules.worlds;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.action.Source;
import dev.universaladmin.modules.worlds.action.SetWorldBorderCenterInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderDamageInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderSizeInput;
import dev.universaladmin.modules.worlds.action.SetWorldBorderWarningInput;
import dev.universaladmin.modules.worlds.action.SetWorldDifficultyInput;
import dev.universaladmin.modules.worlds.action.SetWorldSpawnInput;
import dev.universaladmin.modules.worlds.action.SpawnMove;
import dev.universaladmin.modules.worlds.action.WorldActionIds;
import dev.universaladmin.modules.worlds.action.WorldChange;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.scheduler.ImmediateScheduler;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import org.bukkit.Bukkit;
import org.bukkit.Difficulty;
import org.bukkit.Location;
import org.bukkit.World;
import org.bukkit.WorldBorder;
import org.bukkit.entity.Player;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Every world action answers - with a reason the staff member can use, not with silence or "internal error". */
class WorldActionsWiringTest {

    private final UUID adminId = UUID.randomUUID();
    private final Player admin = mock(Player.class);
    private final World world = mock(World.class);
    private final World nether = mock(World.class);
    private final WorldBorder border = mock(WorldBorder.class);
    private final ActionContext context =
            new ActionContext(Actor.player(adminId, "Admin", PermissionEvaluator.allowAll()), Source.GUI);
    private final ActionRegistry registry = new ActionRegistry();
    private MockedStatic<Bukkit> bukkit;

    @BeforeEach
    void setUp() {
        WorldsModule.registerActions(registry, new ImmediateScheduler());
        when(world.getName()).thenReturn("world");
        when(world.getWorldBorder()).thenReturn(border);
        when(world.getSpawnLocation()).thenReturn(new Location(world, 8, 70, -8));
        when(nether.getName()).thenReturn("world_nether");
        when(admin.getLocation()).thenReturn(new Location(nether, 1, 2, 3));
        bukkit = Mockito.mockStatic(Bukkit.class);
        bukkit.when(() -> Bukkit.getPlayer(adminId)).thenReturn(admin);
        bukkit.when(() -> Bukkit.getWorld("world")).thenReturn(world);
    }

    @AfterEach
    void tearDown() {
        bukkit.close();
    }

    @Test
    void valuesOutsideWhatMinecraftAllowsAreRefusedWithTheLimit() {
        assertEquals("worlds.action.border-size-range", refused(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", 0, null)));
        assertEquals("worlds.action.border-size-range", refused(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", 6e7, null)));
        assertEquals("worlds.action.border-size-range",
                refused(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", Double.NaN, null)));
        assertEquals("worlds.action.border-time-range", refused(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", 100, -5L)));
        assertEquals("worlds.action.border-center-range",
                refused(WorldActionIds.SET_BORDER_CENTER, new SetWorldBorderCenterInput("world", 0, 3e7)));
        assertEquals("worlds.action.border-damage-range",
                refused(WorldActionIds.SET_BORDER_DAMAGE, new SetWorldBorderDamageInput("world", -1, 5)));
        assertEquals("worlds.action.border-distance-range",
                refused(WorldActionIds.SET_BORDER_WARNING, new SetWorldBorderWarningInput("world", -1, 5)));
        // times 20 it no longer fits the ticks the server counts in
        assertEquals("worlds.action.border-time-range",
                refused(WorldActionIds.SET_BORDER_WARNING, new SetWorldBorderWarningInput("world", 5, 200_000_000)));
    }

    @Test
    void ordinaryBorderValuesPass() {
        assertEquals(null, refused(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", 5000, 60L)));
        assertEquals(null, refused(WorldActionIds.SET_BORDER_CENTER, new SetWorldBorderCenterInput("world", -100.5, 0)));
        assertEquals(null, refused(WorldActionIds.SET_BORDER_DAMAGE, new SetWorldBorderDamageInput("world", 0.25, 0)));
        assertEquals(null, refused(WorldActionIds.SET_BORDER_WARNING, new SetWorldBorderWarningInput("world", 5, 15)));
    }

    @Test
    void aChangeTheServerThrowsOnStillGetsAnAnswer() {
        doThrow(new IllegalArgumentException("no")).when(border).setSize(anyDouble());

        CompletableFuture<ActionResult<Void>> result = start(WorldActionIds.SET_BORDER_SIZE, new SetWorldBorderSizeInput("world", 100, null));

        assertTrue(result.isCompletedExceptionally());
    }

    @Test
    void theSpawnOfAWorldYouAreNotInIsNotAnInternalError() {
        assertEquals("worlds.action.other-world", failure(start(WorldActionIds.SET_SPAWN, SetWorldSpawnInput.atActorLocation("world"))));
        verify(world, never()).setSpawnLocation(any(Location.class));

        when(admin.getLocation()).thenReturn(new Location(world, 1, 2, 3));
        when(world.setSpawnLocation(any(Location.class))).thenReturn(true);
        assertInstanceOf(ActionResult.Success.class, start(WorldActionIds.SET_SPAWN, SetWorldSpawnInput.atActorLocation("world")).join());
    }

    @Test
    void theOldSpawnIsToldAndCanBePutBack() {
        Location old = new Location(world, 8, 70, -8);
        when(admin.getLocation()).thenReturn(new Location(world, 1, 2, 3));
        when(world.getSpawnLocation()).thenReturn(old, new Location(world, 1, 2, 3));
        when(world.setSpawnLocation(any(Location.class))).thenReturn(true);

        ActionResult.Success<SpawnMove> result = assertInstanceOf(ActionResult.Success.class,
                registry.<SetWorldSpawnInput, SpawnMove>get(WorldActionIds.SET_SPAWN).orElseThrow()
                        .action().execute(context, SetWorldSpawnInput.atActorLocation("world")).join());

        assertEquals(old, result.value().before());
        assertEquals(List.of("world", "1 2 3", "8 70 -8"), result.messageArgs());
        assertEquals(new SetWorldSpawnInput("world", 8.0, 70.0, -8.0, 0f), SetWorldSpawnInput.at("world", result.value().before()));
    }

    @Test
    void theAuditLogGetsTheOldAndTheNewDifficulty() {
        when(world.getDifficulty()).thenReturn(Difficulty.PEACEFUL);
        SetWorldDifficultyInput input = new SetWorldDifficultyInput("world", Difficulty.HARD);
        ActionDefinition<SetWorldDifficultyInput, WorldChange> definition =
                registry.<SetWorldDifficultyInput, WorldChange>get(WorldActionIds.SET_DIFFICULTY).orElseThrow();

        AuditDetails details = definition.auditDetails().apply(input, definition.action().execute(context, input).join());

        assertEquals("PEACEFUL", details.oldValue());
        assertEquals("HARD", details.newValue());
    }

    @Test
    void theTeleportToTheSpawnAlwaysAnswers() {
        when(admin.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.completedFuture(true));
        assertInstanceOf(ActionResult.Success.class, start(WorldActionIds.TELEPORT_TO_SPAWN, "world").join());
        InOrder order = inOrder(admin);
        order.verify(admin).eject();
        order.verify(admin).teleportAsync(any(Location.class));

        when(admin.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.completedFuture(false));
        assertEquals("worlds.action.teleport-refused", failure(start(WorldActionIds.TELEPORT_TO_SPAWN, "world")));

        when(admin.teleportAsync(any(Location.class))).thenReturn(CompletableFuture.failedFuture(new IllegalStateException("chunk")));
        assertTrue(start(WorldActionIds.TELEPORT_TO_SPAWN, "world").isCompletedExceptionally());
    }

    @Test
    void theAuditLogGetsReadableNumbers() {
        assertEquals(List.of("world", "10000000"), registry.<SetWorldBorderSizeInput, Void>get(WorldActionIds.SET_BORDER_SIZE).orElseThrow()
                .auditArgs().apply(new SetWorldBorderSizeInput("world", 1e7, null)));
        assertEquals(List.of("world", "0", "-12.5"), registry.<SetWorldBorderCenterInput, Void>get(WorldActionIds.SET_BORDER_CENTER).orElseThrow()
                .auditArgs().apply(new SetWorldBorderCenterInput("world", 0, -12.5)));
    }

    private <I> CompletableFuture<ActionResult<Void>> start(ActionId id, I input) {
        return registry.<I, Void>get(id).orElseThrow().action().execute(context, input);
    }

    private static String failure(CompletableFuture<ActionResult<Void>> result) {
        return assertInstanceOf(ActionResult.Failure.class, result.join()).messageKey().value();
    }

    /** The key of what the validators object to, {@code null} if nothing. */
    private <I> String refused(ActionId id, I input) {
        return registry.<I, Void>get(id).orElseThrow().validator().validate(context, input)
                .map(error -> error.messageKey().value()).orElse(null);
    }
}
