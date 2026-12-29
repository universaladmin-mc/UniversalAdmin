package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;

/** The chat protection's settings in words, for the menu and {@code /admin filter}. */
public final class ProtectionTexts {

    private final MessageService messages;
    private final SettingsService settings;
    private final BlockedWordsFile words;

    public ProtectionTexts(MessageService messages, SettingsService settings, BlockedWordsFile words) {
        this.messages = messages;
        this.settings = settings;
        this.words = words;
    }

    public String name(ProtectionRule rule) {
        return messages.get(nameKey(rule));
    }

    public static MessageKey nameKey(ProtectionRule rule) {
        return MessageKey.of("chat.protection.rule." + rule.id() + ".name");
    }

    /** When the rule reacts: "more than 5 messages in 5s". */
    public String limit(ProtectionRule rule) {
        MessageKey key = MessageKey.of("chat.protection.rule." + rule.id() + ".limit");
        return switch (rule) {
            case ADVERTISING -> messages.get(key, settings.get(ProtectionSettings.ALLOWED_ADDRESSES).size());
            case WORDS -> messages.get(key, words.entries().size());
            case FLOOD -> messages.get(key, settings.get(ProtectionSettings.FLOOD_MESSAGES), duration(ProtectionSettings.FLOOD_WITHIN));
            case REPEAT -> messages.get(key, settings.get(ProtectionSettings.REPEAT_TIMES), duration(ProtectionSettings.REPEAT_WITHIN),
                    settings.get(ProtectionSettings.REPEAT_SIMILARITY));
            case STRETCHED -> messages.get(key, settings.get(ProtectionSettings.STRETCHED_MAX));
            case CAPS -> messages.get(key, settings.get(ProtectionSettings.CAPS_PERCENT), settings.get(ProtectionSettings.CAPS_MIN_LETTERS));
        };
    }

    /** What the rule does with a message: "stars instead of the word". */
    public String reaction(ProtectionRule rule, Reaction reaction) {
        return messages.get(MessageKey.of(reaction == Reaction.REPLACE
                ? "chat.protection.rule." + rule.id() + ".replace"
                : "chat.protection.reaction." + reaction.id() + ".does"));
    }

    public String reaction(ProtectionRule rule) {
        return reaction(rule, settings.get(ProtectionSettings.of(rule).reaction()));
    }

    /** "after 3 violations in 10m: spam", or that it never punishes. */
    public String punishment(ProtectionRule rule) {
        ProtectionSettings.RuleKeys keys = ProtectionSettings.of(rule);
        int after = settings.get(keys.punishAfter());
        String template = settings.get(keys.punishTemplate());
        return after <= 0 || template.isBlank()
                ? messages.get(MessageKey.of("chat.protection.punish.never"))
                : messages.get(MessageKey.of("chat.protection.punish.after"), after, duration(keys.punishWithin()), template);
    }

    private String duration(SettingKey<Duration> key) {
        return SettingTypes.DURATION.format(settings.get(key));
    }
}
