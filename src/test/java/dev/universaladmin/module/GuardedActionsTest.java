package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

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
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.modules.players.PlayersModule;
import dev.universaladmin.modules.players.action.AddEffectInput;
import dev.universaladmin.modules.players.action.PlayerActionIds;
import dev.universaladmin.modules.players.action.PlayerTargetInput;
import dev.universaladmin.modules.players.action.RemoveEffectInput;
import dev.universaladmin.modules.players.action.SetDoubleValueInput;
import dev.universaladmin.modules.players.action.SetFloatValueInput;
import dev.universaladmin.modules.players.action.SetGamemodeInput;
import dev.universaladmin.modules.players.action.SetIntValueInput;
import dev.universaladmin.modules.players.action.TeleportInput;
import dev.universaladmin.modules.players.action.TeleportKind;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import java.io.IOException;
import java.lang.reflect.Method;
import java.lang.reflect.RecordComponent;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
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

    private static final UUID PLAYER = UUID.randomUUID();
    private static final String NAME = "Alex";

    /** Done to the server, a world, everybody at once or the one who does it. */
    private static final Set<String> NOT_AGAINST_A_PLAYER = Set.of(
            "chat.clear", "chat.lock", "chat.protection.change", "chat.protection.word-add", "chat.protection.word-remove",
            "chat.slowmode", "chat.staff.message", "chat.staff.toggle", "chat.unlock",
            "moderation.godmode", "moderation.import", "moderation.no-collision", "moderation.staffmode.enter",
            "moderation.staffmode.exit", "moderation.vanish",
            "network.alert", "network.connect", "network.goto",
            "performance.clear-entities",
            "reports.claim", "reports.reject", "reports.resolve", "reports.teleport",
            "schedule.create", "schedule.delete", "schedule.disable", "schedule.edit", "schedule.enable", "schedule.postpone",
            "schedule.run", "schedule.skip",
            "server.broadcast.actionbar", "server.broadcast.message", "server.broadcast.title",
            "server.maintenance.allowed-players", "server.maintenance.disable", "server.maintenance.enable",
            "server.maintenance.network.allowed-players", "server.maintenance.network.disable", "server.maintenance.network.enable",
            "server.restart", "server.restart.cancel", "server.shutdown", "server.shutdown.cancel",
            "settings.set",
            "whitelist.disable", "whitelist.enable", "whitelist.network.disable", "whitelist.network.enable",
            "worlds.border.center", "worlds.border.damage", "worlds.border.size", "worlds.border.warning",
            "worlds.difficulty.set", "worlds.gamerule.set", "worlds.spawn.set", "worlds.teleport-to-spawn",
            "worlds.time.set", "worlds.weather.set");

    /** About a player, but open to everybody who has the permission - or asked somewhere else. */
    private static final Set<String> NOT_ASKED_ABOUT = Set.of(
            "players.get-profile",      // reads what the menus show anyway
            "reports.create",           // everybody may report anybody
            "players.teleport",         // going there; the other kinds are asked, see below
            "players.inventory.edit",   // PlayerItemsPageTest
            "players.enderchest.edit",  // PlayerItemsPageTest
            "moderation.notes.remove"); // NoteActionsTest

    /** The inputs of the actions that share one generic class, which does not tell which it takes. */
    private static final List<Class<?>> PLAYER_INPUTS = List.of(PlayerTargetInput.class, AddEffectInput.class, RemoveEffectInput.class,
            SetDoubleValueInput.class, SetFloatValueInput.class, SetIntValueInput.class, SetGamemodeInput.class);

    /** What takes the input - {@code onMainThread} in actions that share a class going there first. */
    private static final Set<String> INPUT_METHODS = Set.of("execute", "onMainThread");

    @TempDir
    private Path dataFolder;
    private final ActionRegistry actions = new ActionRegistry();
    private final ActionExecutor executor =
            new ActionExecutor(actions, mock(AuditService.class), Logger.getAnonymousLogger());
    private final UniversalAdmin platform = mock(UniversalAdmin.class, RETURNS_DEEP_STUBS);

    @BeforeEach
    void platform() {
        SettingRegistry settings = new SettingRegistry();
        CoreSettings.registerAll(settings);
        ServiceRegistry services = new ServiceRegistry();
        services.register(LoginGuard.class, mock(LoginGuard.class));
        when(platform.actions()).thenReturn(actions);
        when(platform.actionExecutor()).thenReturn(executor);
        when(platform.services()).thenReturn(services);
        when(platform.settingRegistry()).thenReturn(settings);
        when(platform.settings().get(any())).thenAnswer(call -> settings.get(call.<SettingKey<Object>>getArgument(0))
                .map(SettingDefinition::defaultValue).orElse(null));
        when(platform.network().player(anyString())).thenReturn(Optional.empty());
        // NamespacedKey asks for the name or, on newer versions, for the namespace.
        Plugin plugin = mock(Plugin.class, call -> call.getMethod().getReturnType() == String.class
                ? "universaladmin" : RETURNS_DEEP_STUBS.answer(call));
        when(plugin.getDataFolder()).thenReturn(dataFolder.toFile());
        when(plugin.getDataPath()).thenReturn(dataFolder);
        when(platform.plugin()).thenReturn(plugin);
        when(platform.logger()).thenReturn(Logger.getAnonymousLogger());
    }

    @Test
    void everyActionAgainstAPlayerIsGuarded() throws ReflectiveOperationException, IOException {
        Set<String> without = new TreeSet<>();
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            bukkit.when(Bukkit::getTPS).thenReturn(new double[] {20, 20, 20});
            when(Bukkit.getServer().getTPS()).thenReturn(new double[] {20, 20, 20});
            for (Module module : builtInModules()) {
                module.onEnable(ModuleContext.of(module.descriptor().id(), platform));
            }
            for (ActionDefinition<?, ?> definition : actions.all()) {
                Optional<ActionTarget> affected = affected(definition);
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

    /** Every {@code modules/<name>/<Name>Module.java}, so that a new module is looked at, too. */
    private static List<Module> builtInModules() throws ReflectiveOperationException, IOException {
        List<Path> files;
        try (Stream<Path> tree = Files.walk(Path.of("src/main/java/dev/universaladmin/modules"), 2)) {
            files = tree.filter(file -> file.toString().endsWith("Module.java")).toList();
        }
        assertTrue(files.size() >= 12, "Looked in the wrong place: " + files);
        List<Module> modules = new ArrayList<>();
        for (Path file : files) {
            String name = "dev.universaladmin.modules." + file.getParent().getFileName() + "."
                    + file.getFileName().toString().replace(".java", "");
            modules.add((Module) Class.forName(name).getDeclaredConstructor().newInstance());
        }
        return modules;
    }

    /** What the action says for an input that names {@link #PLAYER} wherever it can. */
    @SuppressWarnings("unchecked")
    private static <I> Optional<ActionTarget> affected(ActionDefinition<I, ?> definition) throws ReflectiveOperationException {
        Class<?> type = Arrays.stream(definition.action().getClass().getDeclaredMethods())
                .filter(method -> INPUT_METHODS.contains(method.getName()) && !method.isBridge())
                .map(Method::getParameterTypes).findFirst().orElseThrow()[1];
        if (type != Object.class) {
            return definition.affected().apply((I) sample(type));
        }
        for (Class<?> candidate : PLAYER_INPUTS) {
            try {
                return definition.affected().apply((I) sample(candidate));
            } catch (ClassCastException e) {
                // Not this one.
            }
        }
        throw new AssertionError("No sample input for " + definition.id());
    }

    private static Object sample(Class<?> type) throws ReflectiveOperationException {
        if (type == UUID.class) {
            return PLAYER;
        } else if (type == String.class) {
            return NAME;
        } else if (type == boolean.class) {
            return false;
        } else if (type == int.class) {
            return 1;
        } else if (type == long.class || type == Long.class) {
            return 1L;
        } else if (type == float.class) {
            return 1f;
        } else if (type == double.class) {
            return 1.0;
        } else if (type == Instant.class) {
            return Instant.now();
        } else if (type == Duration.class) {
            return Duration.ofSeconds(1);
        } else if (type == Set.class) {
            return Set.of();
        } else if (type == Map.class) {
            return Map.of();
        } else if (type == Key.class) {
            return Key.core("sample");
        } else if (type.isEnum()) {
            return type.getEnumConstants()[0];
        } else if (!type.isRecord()) {
            return null;
        }
        RecordComponent[] components = type.getRecordComponents();
        Class<?>[] types = new Class<?>[components.length];
        Object[] values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            types[i] = components[i].getType();
            values[i] = sample(types[i]);
        }
        var constructor = type.getDeclaredConstructor(types);
        constructor.setAccessible(true);
        return constructor.newInstance(values);
    }
}
