package dev.universaladmin.settings;

import dev.universaladmin.config.ConfigCompletion;
import dev.universaladmin.config.ConfigFile;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Logger;
import org.bukkit.configuration.file.FileConfiguration;

/**
 * {@link SettingsService} backed by a {@link SettingRegistry} and a Bukkit
 * {@link FileConfiguration} supplier. The supplier (rather than a fixed
 * {@code FileConfiguration} instance) is what lets {@link #reload()} pick up
 * whatever {@code ConfigFile#reload()} most recently read from disk.
 *
 * <p>Settings are resolved once at construction, and lazily on first read
 * for definitions registered later (module and extension settings) - so a
 * module's value in {@code config.yml} applies from the start, without
 * needing an {@code /admin reload}.
 *
 * <p>Resolution never throws: a missing key uses the default; a value that
 * fails to parse ({@link SettingType}) or validate ({@link SettingValidator})
 * is logged as a warning and also falls back to the default. See
 * docs/architecture/overview.md for why settings are never allowed to crash
 * the server.
 */
public final class YamlSettingsService implements SettingsService {

    private final SettingRegistry registry;
    private final Supplier<FileConfiguration> configSupplier;
    private final Supplier<FileConfiguration> editableConfig;
    private final Runnable configSaver;
    private final Logger logger;
    private final Map<String, Object> liveValues = new ConcurrentHashMap<>();

    /** The one the plugin uses: in-game changes go to {@code file}, see {@link ConfigFile}. */
    public YamlSettingsService(SettingRegistry registry, ConfigFile file, Logger logger) {
        this(registry, file::config, file::editable, file::save, logger);
    }

    /**
     * @param configSaver persists {@code configSupplier.get()} to disk after an in-game change; if it
     *                    throws, the change is taken back
     */
    public YamlSettingsService(
            SettingRegistry registry, Supplier<FileConfiguration> configSupplier, Runnable configSaver, Logger logger) {
        this(registry, configSupplier, configSupplier, configSaver, logger);
    }

    private YamlSettingsService(SettingRegistry registry, Supplier<FileConfiguration> configSupplier,
            Supplier<FileConfiguration> editableConfig, Runnable configSaver, Logger logger) {
        this.registry = registry;
        this.configSupplier = configSupplier;
        this.editableConfig = editableConfig;
        this.configSaver = configSaver;
        this.logger = logger;
        applyAll(configSupplier.get(), true);
    }

    /** Read-only variant (in-game changes are applied but never saved) - for tests and tools. */
    public YamlSettingsService(SettingRegistry registry, Supplier<FileConfiguration> configSupplier, Logger logger) {
        this(registry, configSupplier, () -> { }, logger);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T get(SettingKey<T> key) {
        SettingDefinition<T> definition = requireDefinition(key);
        Object value = liveValues.get(key.configPath());
        return value != null ? (T) value : resolveLate(definition);
    }

    /**
     * First read of a setting registered after this service was built -
     * every module and extension registers its settings in its own
     * lifecycle, long after the core settings were resolved at startup.
     * Resolved from the current file exactly like at startup (invalid value
     * -> logged, default used) and cached, so it is not re-parsed per read.
     */
    private synchronized <T> T resolveLate(SettingDefinition<T> definition) {
        Object existing = liveValues.get(definition.key().configPath());
        if (existing != null) {
            @SuppressWarnings("unchecked")
            T cached = (T) existing;
            return cached;
        }
        T resolved = resolveValue(configSupplier.get(), definition, new ArrayList<>());
        liveValues.put(definition.key().configPath(), resolved);
        return resolved;
    }

    @Override
    public <T> SettingValue<T> getValue(SettingKey<T> key) {
        return new SettingValue<>(requireDefinition(key), get(key));
    }

    @Override
    public synchronized ConfigReloadResult reload() {
        return applyAll(configSupplier.get(), false);
    }

    @Override
    public synchronized SettingChange set(String configPath, String rawValue) throws SettingParseException {
        SettingDefinition<?> definition = registry.byPath(configPath)
                .orElseThrow(() -> new IllegalArgumentException("Unknown setting: " + configPath));
        return write(definition, rawValue);
    }

    @Override
    public synchronized SettingChange reset(String configPath) {
        SettingDefinition<?> definition = registry.byPath(configPath)
                .orElseThrow(() -> new IllegalArgumentException("Unknown setting: " + configPath));
        return resetOne(definition);
    }

    @Override
    public synchronized List<SettingChange> waitingForRestart() {
        FileConfiguration config = configSupplier.get();
        List<SettingChange> waiting = new ArrayList<>();
        for (SettingDefinition<?> definition : registry.all()) {
            if (definition.requiresRestart()) {
                waiting(config, definition).ifPresent(waiting::add);
            }
        }
        return List.copyOf(waiting);
    }

    private <T> Optional<SettingChange> waiting(FileConfiguration config, SettingDefinition<T> definition) {
        T used = get(definition.key());
        T saved;
        try {
            Object raw = config.get(definition.key().configPath());
            saved = raw == null ? definition.defaultValue() : definition.type().parse(raw);
        } catch (SettingParseException | RuntimeException e) {
            return Optional.empty(); // was reported when the file was read
        }
        if (Objects.equals(used, saved) || definition.validator().validate(saved).isPresent()) {
            return Optional.empty();
        }
        return Optional.of(new SettingChange(definition,
                definition.sensitive() ? "******" : definition.type().format(used),
                definition.sensitive() ? "******" : definition.type().format(saved), true));
    }

    /**
     * A value in {@code config.yml} that cannot be used - a typing mistake,
     * or out of range - so that another one applies.
     *
     * @param used what applies now, {@code null} for a sensitive setting
     * @param next what applies after a restart, the same as {@code used} for most
     */
    public record UnusableValue(SettingDefinition<?> definition, String used, String next) {
    }

    /** Every {@link UnusableValue}, as the file was last read. */
    public synchronized List<UnusableValue> unusableValues() {
        FileConfiguration config = configSupplier.get();
        List<UnusableValue> unusable = new ArrayList<>();
        for (SettingDefinition<?> definition : registry.all()) {
            unusable(config, definition).ifPresent(unusable::add);
        }
        return List.copyOf(unusable);
    }

    private <T> Optional<UnusableValue> unusable(FileConfiguration config, SettingDefinition<T> definition) {
        String path = definition.key().configPath();
        if (!config.isSet(path) || usable(definition, config.get(path))) {
            return Optional.empty();
        }
        if (definition.sensitive()) {
            return Optional.of(new UnusableValue(definition, null, null));
        }
        return Optional.of(new UnusableValue(definition, definition.type().format(get(definition.key())),
                definition.type().format(insteadOfUnusable(definition).orElse(definition.defaultValue()))));
    }

    private static <T> boolean usable(SettingDefinition<T> definition, Object raw) {
        try {
            return definition.validator().validate(definition.type().parse(raw)).isEmpty();
        } catch (SettingParseException | RuntimeException e) {
            return false; // was reported when the file was read
        }
    }

    private <T> SettingChange write(SettingDefinition<T> definition, String rawValue) throws SettingParseException {
        T parsed = definition.type().parseText(rawValue);
        var validationError = definition.validator().validate(parsed);
        if (validationError.isPresent()) {
            throw new SettingParseException(validationError.get());
        }
        String oldValue = definition.type().format(get(definition.key()));
        save(definition.key().configPath(), definition.type().toYaml(parsed));
        if (!definition.requiresRestart()) {
            liveValues.put(definition.key().configPath(), parsed);
        }
        return new SettingChange(definition, oldValue, definition.type().format(parsed), definition.requiresRestart());
    }

    private <T> SettingChange resetOne(SettingDefinition<T> definition) {
        String oldValue = definition.type().format(get(definition.key()));
        // Written, not removed: ConfigCompletion may add a missing option with another value than the default.
        save(definition.key().configPath(), definition.type().toYaml(definition.defaultValue()));
        if (!definition.requiresRestart()) {
            liveValues.put(definition.key().configPath(), definition.defaultValue());
        }
        return new SettingChange(definition, oldValue, definition.type().format(definition.defaultValue()),
                definition.requiresRestart());
    }

    /** Writes one value to the file - or, if the file cannot be written, leaves it as it was and throws. */
    private void save(String path, Object yaml) {
        FileConfiguration config = editableConfig.get();
        Object before = config.isSet(path) ? config.get(path) : null;
        List<String> comments = config.getComments(path);
        List<String> inlineComments = config.getInlineComments(path);
        config.set(path, yaml);
        try {
            configSaver.run();
        } catch (RuntimeException e) {
            config.set(path, before);
            if (before != null) {
                config.setComments(path, comments);
                config.setInlineComments(path, inlineComments);
            }
            throw e;
        }
    }

    private <T> SettingDefinition<T> requireDefinition(SettingKey<T> key) {
        return registry.get(key).orElseThrow(() -> new IllegalArgumentException("Unregistered setting: " + key));
    }

    private ConfigReloadResult applyAll(FileConfiguration config, boolean initialLoad) {
        List<SettingKey<?>> applied = new ArrayList<>();
        List<SettingKey<?>> pendingRestart = new ArrayList<>();
        List<String> errors = new ArrayList<>();
        for (SettingDefinition<?> definition : registry.all()) {
            resolveOne(config, definition, initialLoad, applied, pendingRestart, errors);
        }
        return new ConfigReloadResult(List.copyOf(applied), List.copyOf(pendingRestart), List.copyOf(errors));
    }

    private <T> void resolveOne(
            FileConfiguration config,
            SettingDefinition<T> definition,
            boolean initialLoad,
            List<SettingKey<?>> applied,
            List<SettingKey<?>> pendingRestart,
            List<String> errors) {
        String path = definition.key().configPath();
        T resolved = resolveValue(config, definition, errors);

        if (!initialLoad
                && definition.requiresRestart()
                && liveValues.containsKey(path)
                && !Objects.equals(liveValues.get(path), resolved)) {
            pendingRestart.add(definition.key());
            logger.warning(() -> "Setting " + definition.key()
                    + " changed but requires a restart to take effect - keeping the previous value for now.");
            return;
        }

        liveValues.put(path, resolved);
        applied.add(definition.key());
    }

    private <T> T resolveValue(FileConfiguration config, SettingDefinition<T> definition, List<String> errors) {
        String path = definition.key().configPath();
        if (!config.isSet(path)) {
            return definition.defaultValue();
        }
        Object raw = config.get(path);
        try {
            T parsed = definition.type().parse(raw);
            var validationError = definition.validator().validate(parsed);
            if (validationError.isPresent()) {
                return fallback(definition, "Invalid value for '" + path + "': " + validationError.get() + ".", errors);
            }
            return parsed;
        } catch (SettingParseException | RuntimeException e) {
            // RuntimeException too: a type (an extension may bring its own) that
            // stumbles over a value must not keep the server from starting.
            return fallback(definition, "Could not parse '" + path + "' as " + definition.type().describe() + ": " + e.getMessage() + ".", errors);
        }
    }

    /** The value instead of one that cannot be used, after telling the owner. */
    private <T> T fallback(SettingDefinition<T> definition, String problem, List<String> errors) {
        Optional<T> other = insteadOfUnusable(definition);
        T value = other.orElse(definition.defaultValue());
        String message = problem + (other.isPresent() ? " Using " + value + " until this is corrected." : " Using default (" + value + ").");
        errors.add(message);
        logger.warning(message);
        return value;
    }

    /** For the few settings where the default would be the wrong thing to fall back to. */
    private static <T> Optional<T> insteadOfUnusable(SettingDefinition<T> definition) {
        Optional<Object> other = ConfigCompletion.valueIfUnusable(definition.key().configPath());
        if (other.isEmpty()) {
            return Optional.empty();
        }
        try {
            return Optional.of(definition.type().parse(other.get()));
        } catch (SettingParseException e) {
            throw new IllegalStateException("The update value of " + definition.key() + " does not fit", e);
        }
    }
}
