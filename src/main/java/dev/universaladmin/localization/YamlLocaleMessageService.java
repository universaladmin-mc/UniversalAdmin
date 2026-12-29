package dev.universaladmin.localization;

import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.text.Format;
import java.text.MessageFormat;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.minimessage.MiniMessage;
import org.bukkit.configuration.InvalidConfigurationException;
import org.bukkit.configuration.file.YamlConfiguration;
import org.bukkit.entity.Player;

/**
 * {@link MessageService} backed by YAML files, in two layers per locale:
 *
 * <ol>
 *   <li><b>Overrides</b> - every {@code lang/*.yml} in the plugin's data
 *       folder, i.e. what the server owner edited. Re-read by {@link #reload()}.
 *   <li><b>Bundled defaults</b> - the {@code lang/<locale>.yml} files shipped
 *       inside the plugin jar, plus anything an extension added via
 *       {@link #registerDefaults}.
 * </ol>
 *
 * The bundled layer is what makes upgrades safe: the data-folder copy of
 * {@code en_US.yml} is written once, on first start, and never overwritten -
 * a key added in a later version is still found in the jar's own copy
 * instead of rendering as {@code [missing: ...]}.
 *
 * <p>Resolution order: override(active) → bundled(active) →
 * override({@code en_US}) → bundled({@code en_US}) → a visible
 * {@code [missing: key]} marker (logged once per key). The active locale is
 * read fresh from {@link CoreSettings#LANGUAGE} on every call, so changing
 * {@code general.language} takes effect on {@code /admin reload}.
 *
 * <p>String arguments are MiniMessage-escaped before substitution - see
 * {@link MessageService}'s javadoc.
 */
public final class YamlLocaleMessageService implements MessageService {

    private static final String FALLBACK_LOCALE = "en_US";

    private final Path langDirectory;
    private final SettingsService settingsService;
    private final Logger logger;
    private final Map<String, Map<String, String>> bundled = new ConcurrentHashMap<>();
    private volatile Map<String, Map<String, String>> overrides;
    private final Set<String> warnedMissingKeys = ConcurrentHashMap.newKeySet();

    /**
     * @param langDirectory   the data-folder {@code lang/} directory holding the server owner's overrides
     * @param bundledResource opens a bundled resource such as {@code "lang/en_US.yml"}, or returns {@code null}
     *                        if there is none - typically {@code plugin::getResource}
     * @param bundledLocales  which bundled locale files to load through {@code bundledResource}
     */
    public YamlLocaleMessageService(
            Path langDirectory,
            Function<String, InputStream> bundledResource,
            List<String> bundledLocales,
            SettingsService settingsService,
            Logger logger) {
        this.langDirectory = langDirectory;
        this.settingsService = settingsService;
        this.logger = logger;
        for (String locale : bundledLocales) {
            loadBundled(bundledResource, locale);
        }
        this.overrides = loadOverrides();
    }

    /** Overrides only, no bundled layer - kept for tests and tools that only have a directory. */
    public YamlLocaleMessageService(Path langDirectory, SettingsService settingsService, Logger logger) {
        this(langDirectory, resource -> null, List.of(), settingsService, logger);
    }

    /** In the language of this thread's {@link LocaleScope} - the server's when there is none. */
    @Override
    public String get(MessageKey key, Object... args) {
        return format(key, resolveTemplate(LocaleScope.current(), key), args);
    }

    @Override
    public String get(String locale, MessageKey key, Object... args) {
        return format(key, resolveTemplate(locale, key), args);
    }

    /**
     * The language of {@code player}'s game if there are texts in it (bundled
     * or the server owner's) - the exact one, otherwise one of the same
     * language (de_AT gets de_DE) - and per-player language is on.
     */
    @Override
    public String localeOf(Player player) {
        if (!settingsService.get(CoreSettings.PER_PLAYER_LANGUAGE)) {
            return null;
        }
        Locale game = player.locale();
        String exact = null;
        String sameLanguage = null;
        for (String locale : availableLocales()) {
            if (locale.equalsIgnoreCase(game.toString())) {
                exact = locale;
            } else if (sameLanguage == null && locale.toLowerCase(Locale.ROOT).startsWith(game.getLanguage().toLowerCase(Locale.ROOT) + "_")) {
                sameLanguage = locale;
            }
        }
        return exact != null ? exact : sameLanguage;
    }

    private String format(MessageKey key, String template, Object... args) {
        if (args.length == 0) {
            return template;
        }
        try {
            MessageFormat pattern = new MessageFormat(template);
            Format[] formats = pattern.getFormatsByArgumentIndex();
            Object[] safeArgs = new Object[args.length];
            for (int i = 0; i < args.length; i++) {
                boolean ownFormat = i < formats.length && formats[i] != null;
                safeArgs[i] = isWholeNumber(args[i]) && !ownFormat ? args[i].toString() : sanitize(args[i]);
            }
            return pattern.format(safeArgs);
        } catch (IllegalArgumentException e) {
            // A broken pattern in a server owner's override (an unbalanced
            // brace or quote) must not turn every use of the key into an
            // exception - show the raw template instead and say why once.
            if (warnedMissingKeys.add("format:" + key.value())) {
                logger.warning(() -> "Message '" + key.value() + "' is not a valid MessageFormat pattern: " + e.getMessage());
            }
            return template;
        }
    }

    @Override
    public boolean has(MessageKey key) {
        String scoped = LocaleScope.current();
        String activeLocale = settingsService.get(CoreSettings.LANGUAGE);
        return scoped != null && lookup(scoped, key.value()) != null
                || lookup(activeLocale, key.value()) != null || lookup(FALLBACK_LOCALE, key.value()) != null;
    }

    @Override
    public void registerDefaults(String locale, Map<String, String> messages) {
        bundled.computeIfAbsent(locale, ignored -> new ConcurrentHashMap<>()).putAll(messages);
    }

    @Override
    public void reload() {
        overrides = loadOverrides();
        warnedMissingKeys.clear();
    }

    @Override
    public Set<String> availableLocales() {
        Set<String> locales = new TreeSet<>(bundled.keySet());
        locales.addAll(overrides.keySet());
        return locales;
    }

    /**
     * Written as they are, unless the text has a format of its own
     * ({@code {0,number}}): MessageFormat would turn warning 1234 into
     * "1,234" - or "1.234", by the server's system language -, and the id
     * staff type into the next command would not be one.
     */
    private static boolean isWholeNumber(Object arg) {
        return arg instanceof Integer || arg instanceof Long || arg instanceof Short || arg instanceof Byte;
    }

    private static Object sanitize(Object arg) {
        if (arg instanceof Markup markup) {
            return markup.value();
        }
        if (arg instanceof String text) {
            // A section sign from a name or a reason would colour the rest of the message.
            String escaped = MiniMessage.miniMessage().escapeTags(text.replace('\u00a7', '&'));
            // A single backslash at the end would escape the template's next tag.
            int end = escaped.length();
            while (end > 0 && escaped.charAt(end - 1) == '\\') {
                end--;
            }
            return (escaped.length() - end) % 2 == 0 ? escaped : escaped + '\\';
        }
        return arg;
    }

    /** {@code locale} (a player's, may be {@code null}), then the server's language, then en_US. */
    private String resolveTemplate(String locale, MessageKey key) {
        String activeLocale = settingsService.get(CoreSettings.LANGUAGE);
        String template = locale == null ? null : lookup(locale, key.value());
        if (template == null) {
            template = lookup(activeLocale, key.value());
        }
        if (template == null && !FALLBACK_LOCALE.equals(activeLocale)) {
            template = lookup(FALLBACK_LOCALE, key.value());
        }
        if (template != null) {
            return template;
        }
        if (warnedMissingKeys.add(key.value())) {
            logger.warning(() -> "Missing localization key '" + key.value() + "' in locale '" + activeLocale
                    + "' and fallback '" + FALLBACK_LOCALE + "'.");
        }
        return "[missing: " + key.value() + "]";
    }

    private String lookup(String locale, String key) {
        String value = overrides.getOrDefault(locale, Map.of()).get(key);
        return value != null ? value : bundled.getOrDefault(locale, Map.of()).get(key);
    }

    private void loadBundled(Function<String, InputStream> bundledResource, String locale) {
        String resource = "lang/" + locale + ".yml";
        try (InputStream in = bundledResource.apply(resource)) {
            if (in == null) {
                logger.warning(() -> "Bundled locale file " + resource + " not found - skipping it.");
                return;
            }
            YamlConfiguration config = new YamlConfiguration();
            config.loadFromString(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            registerDefaults(locale, flatten(config));
        } catch (IOException | InvalidConfigurationException e) {
            // A broken *bundled* file is a packaging bug, but it still must
            // not take the whole plugin down - the other layers keep working.
            logger.log(Level.SEVERE, "Failed to load bundled locale file " + resource, e);
        }
    }

    private Map<String, Map<String, String>> loadOverrides() {
        File[] files = langDirectory.toFile().listFiles((dir, name) -> name.endsWith(".yml"));
        if (files == null) {
            return Map.of();
        }
        Map<String, Map<String, String>> loaded = new HashMap<>();
        for (File file : files) {
            String locale = file.getName().substring(0, file.getName().length() - ".yml".length());
            YamlConfiguration config = new YamlConfiguration();
            try {
                config.load(file);
                loaded.put(locale, flatten(config));
            } catch (IOException | InvalidConfigurationException e) {
                logger.log(Level.SEVERE, "Could not read " + file + " - its overrides are ignored until it is fixed "
                        + "(bundled texts are used instead). Cause: " + e.getMessage());
            }
        }
        return Map.copyOf(loaded);
    }

    private static Map<String, String> flatten(YamlConfiguration config) {
        Map<String, String> flat = new LinkedHashMap<>();
        for (String key : config.getKeys(true)) {
            if (config.isString(key)) {
                flat.put(key, config.getString(key));
            }
        }
        return flat;
    }
}
