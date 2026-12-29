package dev.universaladmin.module;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.audit.AuditService;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.login.LoginGuard;
import dev.universaladmin.modules.players.action.AddEffectInput;
import dev.universaladmin.modules.players.action.PlayerTargetInput;
import dev.universaladmin.modules.players.action.RemoveEffectInput;
import dev.universaladmin.modules.players.action.SetDoubleValueInput;
import dev.universaladmin.modules.players.action.SetFloatValueInput;
import dev.universaladmin.modules.players.action.SetGamemodeInput;
import dev.universaladmin.modules.players.action.SetIntValueInput;
import dev.universaladmin.permission.PermissionRegistry;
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
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.mockito.MockedStatic;

/**
 * Every built-in module, enabled without a server: what they register is
 * real, everything they talk to is a mock. For tests that look at all of
 * them - and at the ones added later, since the modules are found on disk.
 */
public final class BuiltInModules {

    /** The player every {@linkplain #sample sample input} names, wherever it names one. */
    public static final UUID PLAYER = UUID.randomUUID();
    public static final String PLAYER_NAME = "Alex";

    /** The inputs of the actions that share one generic class, which does not tell which it takes. */
    private static final List<Class<?>> PLAYER_INPUTS = List.of(PlayerTargetInput.class, AddEffectInput.class, RemoveEffectInput.class,
            SetDoubleValueInput.class, SetFloatValueInput.class, SetIntValueInput.class, SetGamemodeInput.class);

    /** What takes the input - {@code onMainThread} in actions that share a class going there first. */
    private static final Set<String> INPUT_METHODS = Set.of("execute", "onMainThread");

    private final ActionRegistry actions = new ActionRegistry();
    private final PermissionRegistry permissions = new PermissionRegistry();
    private final ActionExecutor executor =
            new ActionExecutor(actions, mock(AuditService.class, RETURNS_DEEP_STUBS), Logger.getAnonymousLogger());
    private final UniversalAdmin platform = mock(UniversalAdmin.class, RETURNS_DEEP_STUBS);

    public BuiltInModules(Path dataFolder) {
        SettingRegistry settings = new SettingRegistry();
        CoreSettings.registerAll(settings);
        ServiceRegistry services = new ServiceRegistry();
        services.register(LoginGuard.class, mock(LoginGuard.class));
        when(platform.actions()).thenReturn(actions);
        when(platform.actionExecutor()).thenReturn(executor);
        when(platform.permissions()).thenReturn(permissions);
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

    public UniversalAdmin platform() {
        return platform;
    }

    public ActionRegistry actions() {
        return actions;
    }

    public ActionExecutor executor() {
        return executor;
    }

    public PermissionRegistry permissions() {
        return permissions;
    }

    /** Enables all of them; {@code Bukkit} has to be mocked for as long as they are used. */
    public void enable(MockedStatic<Bukkit> bukkit) throws ReflectiveOperationException, IOException {
        bukkit.when(Bukkit::getTPS).thenReturn(new double[] {20, 20, 20});
        when(Bukkit.getServer().getTPS()).thenReturn(new double[] {20, 20, 20});
        for (Module module : all()) {
            module.onEnable(ModuleContext.of(module.descriptor().id(), platform));
        }
    }

    /** Every {@code modules/<name>/<Name>Module.java}, so that a new module is looked at, too. */
    private static List<Module> all() throws ReflectiveOperationException, IOException {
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

    /** Whom the action says it affects, for its {@linkplain #input sample input}. */
    public static <I, R> Optional<ActionTarget> affected(ActionDefinition<I, R> definition) throws ReflectiveOperationException {
        return definition.affected().apply(input(definition));
    }

    /** An input for the action that names {@link #PLAYER} wherever it can. */
    @SuppressWarnings("unchecked")
    public static <I, R> I input(ActionDefinition<I, R> definition) throws ReflectiveOperationException {
        Class<?> type = Arrays.stream(definition.action().getClass().getDeclaredMethods())
                .filter(method -> INPUT_METHODS.contains(method.getName()) && !method.isBridge())
                .map(Method::getParameterTypes).findFirst().orElseThrow()[1];
        if (type != Object.class) {
            return (I) sample(type);
        }
        for (Class<?> candidate : PLAYER_INPUTS) {
            try {
                definition.affected().apply((I) sample(candidate));
                return (I) sample(candidate);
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
            return PLAYER_NAME;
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
