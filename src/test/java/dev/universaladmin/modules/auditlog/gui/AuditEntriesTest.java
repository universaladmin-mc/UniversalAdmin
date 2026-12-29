package dev.universaladmin.modules.auditlog.gui;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.Action;
import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionDefinition;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionRegistry;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.audit.AuditEventType;
import dev.universaladmin.core.UniversalAdmin;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.Module;
import dev.universaladmin.module.ModuleContext;
import dev.universaladmin.module.ModuleResources;
import dev.universaladmin.modules.alerts.AlertsModule;
import dev.universaladmin.modules.auditlog.AuditLogModule;
import dev.universaladmin.modules.chat.ChatModule;
import dev.universaladmin.modules.moderation.ModerationModule;
import dev.universaladmin.modules.network.NetworkModule;
import dev.universaladmin.modules.nick.NickModule;
import dev.universaladmin.modules.notices.NoticesModule;
import dev.universaladmin.modules.performance.PerformanceModule;
import dev.universaladmin.modules.players.PlayersModule;
import dev.universaladmin.modules.players.action.PlayerTargetInput;
import dev.universaladmin.modules.ranks.RanksModule;
import dev.universaladmin.modules.reports.ReportsModule;
import dev.universaladmin.modules.server.ServerModule;
import dev.universaladmin.modules.settings.SettingsModule;
import dev.universaladmin.modules.whitelist.WhitelistModule;
import dev.universaladmin.modules.worlds.WorldsModule;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingRegistry;
import dev.universaladmin.settings.SettingsService;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.Constructor;
import java.lang.reflect.ParameterizedType;
import java.lang.reflect.RecordComponent;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.logging.Logger;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.plugin.Plugin;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/**
 * Every action a built-in module registers against its {@code audit.entry.*}
 * texts: the sentence must be there in both languages and get a value for
 * every placeholder. When it does not, the audit log quietly shows the
 * stored English summary instead - nobody notices until they read it.
 *
 * <p>The modules are enabled as the plugin does it, with a mocked platform,
 * and each action gets an input built from its input type - so an action
 * added later is checked without anybody thinking of this test.
 */
class AuditEntriesTest {

    private static final List<Module> MODULES = List.of(
            new PlayersModule(), new ModerationModule(), new ServerModule(), new WorldsModule(), new WhitelistModule(),
            new PerformanceModule(), new AuditLogModule(), new SettingsModule(), new ReportsModule(), new ChatModule(),
            new NickModule(), new NetworkModule(), new RanksModule(), new NoticesModule(), new AlertsModule());

    /** Their input holds a potion effect type, which only exists on a running server. */
    private static final Set<String> NEEDS_A_SERVER = Set.of("core:players.effects.add", "core:players.effects.remove");

    private static final Map<String, ActionDefinition<?, ?>> ACTIONS = new LinkedHashMap<>();
    private static final Map<String, String> MODULE_OF_ACTION = new LinkedHashMap<>();

    @BeforeAll
    static void enableEveryModule() {
        try (MockedStatic<Bukkit> bukkit = Mockito.mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            when(Bukkit.getServer().getTPS()).thenReturn(new double[] {20, 20, 20});
            for (Module module : MODULES) {
                ActionRegistry actions = new ActionRegistry();
                module.onEnable(new ModuleContext(module.descriptor().id(), platform(actions), Logger.getAnonymousLogger(),
                        mock(ModuleResources.class)));
                actions.all().forEach(action -> {
                    ACTIONS.put(action.id().toString(), action);
                    MODULE_OF_ACTION.put(action.id().toString(), module.descriptor().id().key().name());
                });
            }
        }
    }

    @Test
    void everyAuditedActionHasASentenceWithAllItsValuesInBothLanguages() {
        List<String> problems = new ArrayList<>();
        for (String language : List.of("en_US", "de_DE")) {
            MessageService messages = RealMessages.load(language);
            audited().forEach(action -> check(language, messages, action, problems));
        }
        assertTrue(ACTIONS.size() > 80, () -> "only found " + ACTIONS.keySet());
        assertTrue(problems.isEmpty(), () -> String.join("\n", problems));
    }

    @Test
    void everyActionNamesItsModule() {
        // The module filter of the audit log finds nothing else.
        List<String> wrong = audited()
                .filter(action -> !MODULE_OF_ACTION.get(action.id().toString()).equals(action.module()))
                .map(action -> action.id() + " says " + action.module()).toList();
        assertEquals(List.of(), wrong);
    }

    private static Stream<ActionDefinition<?, ?>> audited() {
        return ACTIONS.values().stream().filter(ActionDefinition::audited);
    }

    @SuppressWarnings("unchecked")
    private static void check(String language, MessageService messages, ActionDefinition<?, ?> action, List<String> problems) {
        ActionDefinition<Object, Object> definition = (ActionDefinition<Object, Object>) action;
        List<Object> inputs = inputsFor(definition);
        if (inputs.isEmpty() && !NEEDS_A_SERVER.contains(definition.id().toString())) {
            problems.add(action.id() + ": no input for it - teach AuditEntriesTest its input type");
        }
        for (Object input : inputs) {
            if (inputs.indexOf(input) > 0 && refused(definition, input)) {
                continue; // without its reason it never gets as far as the audit log
            }
            String where = language + " " + action.id() + " " + input + ": ";
            List<?> args;
            Optional<ActionTarget> target;
            try {
                args = definition.auditArgs().apply(input);
                target = definition.targetExtractor().apply(input);
                definition.auditSummary().apply(input);
            } catch (RuntimeException e) {
                problems.add(where + e);
                continue;
            }
            Map<String, Object> metadata = new LinkedHashMap<>();
            for (int i = 0; i < args.size(); i++) {
                metadata.put(ActionExecutor.AUDIT_ARG_PREFIX + i, String.valueOf(args.get(i)));
            }
            AuditEvent.Builder event = AuditEvent.builder(new AuditEventType(definition.id().key()), Actor.console(), Source.GUI, "STORED SUMMARY")
                    .metadata(metadata);
            target.ifPresent(event::target);
            String title = plain(AuditTexts.title(messages, event.build()));
            String sentence = plain(AuditTexts.sentence(messages, event.build()));
            if (title.equals(definition.id().toString())) {
                problems.add(where + "no title");
            }
            if (sentence.endsWith("STORED SUMMARY")) {
                problems.add(where + "no sentence, or one that asks for more than " + args + " and target " + target);
            }
            if (sentence.contains("lang:") || sentence.contains("text:") || sentence.contains("null")) {
                problems.add(where + sentence);
            }
        }
    }

    private static boolean refused(ActionDefinition<Object, Object> definition, Object input) {
        return definition.validator().validate(new ActionContext(Actor.console(), Source.GUI), input).isPresent();
    }

    private static String plain(Component component) {
        return PlainTextComponentSerializer.plainText().serialize(component);
    }

    // ---- a platform with the default settings ----

    private static UniversalAdmin platform(ActionRegistry actions) {
        SettingRegistry registry = new SettingRegistry();
        CoreSettings.registerAll(registry);
        SettingsService settings = mock(SettingsService.class);
        when(settings.get(any())).thenAnswer(call -> registry.get((SettingKey<?>) call.getArgument(0))
                .map(SettingDefinition::defaultValue).orElse(null));
        // namespace() by its name: the oldest supported Paper does not have it yet.
        Plugin plugin = mock(Plugin.class, call -> call.getMethod().getName().equals("namespace")
                ? "universaladmin" : RETURNS_DEEP_STUBS.answer(call));
        when(plugin.getName()).thenReturn("UniversalAdmin");
        UniversalAdmin platform = mock(UniversalAdmin.class, RETURNS_DEEP_STUBS);
        when(platform.actions()).thenReturn(actions);
        when(platform.settingRegistry()).thenReturn(registry);
        when(platform.settings()).thenReturn(settings);
        when(platform.plugin()).thenReturn(plugin);
        when(platform.network().serverName()).thenReturn("lobby");
        return platform;
    }

    // ---- inputs ----

    /** One input with every value - for each of its kinds if it has several - and one without the reason or message it can have. */
    private static List<Object> inputsFor(ActionDefinition<Object, Object> definition) {
        Type inputType = inputTypeOf(definition.action().getClass());
        if (inputType instanceof Class<?> type) {
            return type == Void.class ? Arrays.asList((Object) null) : samples(type);
        }
        if (inputType instanceof ParameterizedType parameterized) {
            return samples((Class<?>) parameterized.getRawType());
        }
        // A generic action (OnlinePlayerAction): the first input type its own code accepts.
        for (Class<?> candidate : playerInputs()) {
            try {
                List<Object> samples = samples(candidate);
                samples.forEach(sample -> {
                    definition.targetExtractor().apply(sample);
                    definition.auditArgs().apply(sample);
                    definition.auditSummary().apply(sample);
                });
                return samples;
            } catch (ClassCastException | IllegalArgumentException next) {
                // not this one
            }
        }
        return List.of();
    }

    private static Type inputTypeOf(Class<?> action) {
        for (Class<?> type = action; type != null; type = type.getSuperclass()) {
            for (Type implemented : type.getGenericInterfaces()) {
                if (implemented instanceof ParameterizedType parameterized && parameterized.getRawType() == Action.class) {
                    return parameterized.getActualTypeArguments()[0];
                }
            }
        }
        return null;
    }

    private static List<Class<?>> playerInputs() {
        String packageName = PlayerTargetInput.class.getPackageName();
        try (Stream<Path> files = Files.list(Path.of("src/main/java", packageName.replace('.', '/')))) {
            return files.map(file -> file.getFileName().toString().replace(".java", ""))
                    .sorted()
                    .<Class<?>>map(name -> classOf(packageName + "." + name))
                    .filter(Class::isRecord)
                    .toList();
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    private static Class<?> classOf(String name) {
        try {
            return Class.forName(name);
        } catch (ClassNotFoundException e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<Object> samples(Class<?> type) {
        Set<Object> samples = new LinkedHashSet<>();
        samples.add(sample(type, type, false));
        if (type.isRecord()) {
            for (RecordComponent component : type.getRecordComponents()) {
                if (component.getType().isEnum()) {
                    for (Object constant : component.getType().getEnumConstants()) {
                        samples.add(record(type, false, constant));
                    }
                }
            }
            try {
                samples.add(sample(type, type, true));
            } catch (IllegalArgumentException required) {
                // the type insists on the value
            }
        }
        return List.copyOf(samples);
    }

    private static Object sample(Class<?> type, Type generic, boolean withoutReason) {
        if (type == String.class) {
            return "sample";
        } else if (type == UUID.class) {
            return UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        } else if (type == boolean.class || type == Boolean.class) {
            return true;
        } else if (type == int.class || type == Integer.class) {
            return 3;
        } else if (type == long.class || type == Long.class) {
            return 3L;
        } else if (type == double.class || type == Double.class) {
            return 2.5;
        } else if (type == float.class || type == Float.class) {
            return 0.5f;
        } else if (type == Duration.class) {
            return Duration.ofMinutes(90);
        } else if (type == Instant.class) {
            return Instant.parse("2026-01-01T12:00:00Z");
        } else if (type == MessageKey.class) {
            return MessageKey.of("audit.entry.core.chat-lock.title"); // any text there is
        } else if (type.isEnum()) {
            return type.getEnumConstants()[0];
        } else if (type == Set.class || type == List.class || type == Collection.class) {
            Class<?> element = generic instanceof ParameterizedType parameterized
                    && parameterized.getActualTypeArguments()[0] instanceof Class<?> known ? known : String.class;
            return type == List.class ? List.of(sample(element, element, false)) : Set.of(sample(element, element, false));
        } else if (type == Optional.class) {
            return Optional.empty();
        } else if (type.isRecord()) {
            return record(type, withoutReason, null);
        }
        try {
            return mock(type, RETURNS_DEEP_STUBS);
        } catch (RuntimeException | LinkageError e) {
            throw new IllegalArgumentException("Cannot build a " + type.getSimpleName() + " without a server", e);
        }
    }

    /** @param constant the value of the component with that enum type, {@code null} for its first one */
    private static Object record(Class<?> type, boolean withoutReason, Object constant) {
        RecordComponent[] components = type.getRecordComponents();
        Object[] values = new Object[components.length];
        for (int i = 0; i < components.length; i++) {
            boolean leaveOut = withoutReason && Set.of("reason", "message", "note").contains(components[i].getName())
                    && !components[i].getType().isPrimitive();
            values[i] = components[i].getType().isInstance(constant) ? constant : leaveOut ? null : sample(components[i].getType(), components[i].getGenericType(), withoutReason);
        }
        try {
            Constructor<?> constructor = type.getDeclaredConstructor(
                    Arrays.stream(components).map(RecordComponent::getType).toArray(Class<?>[]::new));
            constructor.setAccessible(true);
            return constructor.newInstance(values);
        } catch (ReflectiveOperationException e) {
            throw new IllegalArgumentException("Cannot build a " + type.getSimpleName(), e);
        }
    }
}
