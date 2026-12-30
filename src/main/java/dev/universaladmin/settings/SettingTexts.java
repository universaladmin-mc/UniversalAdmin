package dev.universaladmin.settings;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.time.Duration;
import java.util.Locale;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Settings the way a server owner reads them, in the reader's language:
 * "Ask before risky clicks: on" instead of {@code gui.confirmations = true}.
 * The names are in the language files under {@code settings.entry.<path>};
 * a setting without one, of an extension perhaps, shows its path.
 */
public final class SettingTexts {

    /** What {@link SettingValidators} says about a value out of range. */
    private static final Pattern RANGE = Pattern.compile("must be between (\\S+) and (\\S+) \\(was .*\\)", Pattern.DOTALL);

    private SettingTexts() {
    }

    public static String name(MessageService messages, String path) {
        return nameKey(messages, path).map(messages::get).orElse(path);
    }

    /** What the setting is for; its own (English) description if the language has no text for it. */
    public static String description(MessageService messages, SettingDefinition<?> definition) {
        return text(messages, "settings.entry." + definition.key().configPath() + ".description").orElse(definition.description());
    }

    /** {@code formatted} - a value as {@link SettingType#format} writes it - as a word where there is one: "on", "English". */
    public static String value(MessageService messages, String path, String formatted) {
        if (path.equals(CoreSettings.LANGUAGE.configPath())) {
            return language(formatted);
        }
        return valueKey(messages, path, formatted).map(messages::get).orElse(formatted);
    }

    /** The {@link MessageKey} of a setting's name, for texts that are read by several people. */
    static Optional<MessageKey> nameKey(MessageService messages, String path) {
        return existing(messages, "settings.entry." + path + ".name");
    }

    /** The name of a setting as an argument of an action's result: whoever shows it makes the text of it. */
    public static Object label(MessageService messages, String path) {
        return nameKey(messages, path).map(Object.class::cast).orElse(path);
    }

    static Optional<MessageKey> valueKey(MessageService messages, String path, String formatted) {
        return switch (formatted) {
            case "true" -> Optional.of(MessageKey.of("settings.value.on"));
            case "false" -> Optional.of(MessageKey.of("settings.value.off"));
            case "" -> Optional.of(MessageKey.of("settings.value.empty"));
            // Only a word can be part of a key; a list or a message is no choice with a name.
            default -> formatted.matches("[A-Za-z0-9_-]+") ? existing(messages, "settings.entry." + path + ".value." + formatted) : Optional.empty();
        };
    }

    /** {@code de_DE} as "Deutsch": a language is called what its speakers call it. */
    private static String language(String locale) {
        Locale language = Locale.forLanguageTag(locale.replace('_', '-'));
        String name = language.getDisplayLanguage(language);
        return name.isEmpty() ? locale : name.substring(0, 1).toUpperCase(language) + name.substring(1);
    }

    /** What one has to type for a setting of this type. */
    public static String expected(MessageService messages, SettingType<?> type) {
        String key = type == SettingTypes.INTEGER || type == SettingTypes.LONG ? "settings.expected.whole-number"
                : type == SettingTypes.DOUBLE ? "settings.expected.number"
                : type == SettingTypes.DURATION ? "settings.expected.duration"
                : type == SettingTypes.STRING_LIST ? "settings.expected.list"
                : type == SettingTypes.STRING ? "settings.expected.text" : null;
        return key == null ? type.describe() : messages.get(MessageKey.of(key));
    }

    /** Why {@code typed} cannot be the setting's value - empty if it can. */
    public static <T> Optional<String> problem(MessageService messages, SettingDefinition<T> definition, String typed) {
        T value;
        try {
            value = definition.type().parseText(typed);
        } catch (SettingParseException e) {
            return Optional.of(messages.get(MessageKey.of("settings.problem.type"), typed.trim(), expected(messages, definition.type())));
        }
        return definition.validator().validate(value).map(problem -> {
            Matcher range = RANGE.matcher(problem);
            return range.matches()
                    ? messages.get(MessageKey.of("settings.problem.range"), bound(range.group(1)), bound(range.group(2)))
                    : problem;
        });
    }

    /** {@code PT5M} the way it is typed, {@code 5m}; a number stays what it is. */
    private static String bound(String value) {
        return value.startsWith("P") ? SettingTypes.DURATION.format(Duration.parse(value)) : value;
    }

    private static Optional<String> text(MessageService messages, String key) {
        return existing(messages, key).map(messages::get);
    }

    private static Optional<MessageKey> existing(MessageService messages, String key) {
        return Optional.of(MessageKey.of(key)).filter(messages::has);
    }
}
