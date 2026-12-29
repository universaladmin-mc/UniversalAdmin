package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingValidator;
import dev.universaladmin.settings.SettingValidators;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Settings of the chat protection, under {@code chat.protection.*} in config.yml. */
public final class ProtectionSettings {

    /** The settings every rule has. */
    public record RuleKeys(
            SettingKey<Boolean> enabled,
            SettingKey<Reaction> reaction,
            SettingKey<Boolean> notifyStaff,
            SettingKey<Integer> punishAfter,
            SettingKey<Duration> punishWithin,
            SettingKey<String> punishTemplate) {
    }

    public static final SettingKey<Boolean> ENABLED = key("enabled");
    public static final SettingKey<Boolean> COMMANDS = key("applies-to.commands");
    public static final SettingKey<Boolean> SIGNS = key("applies-to.signs");
    public static final SettingKey<Boolean> BOOKS = key("applies-to.books");
    public static final SettingKey<Boolean> ANVILS = key("applies-to.anvils");
    public static final SettingKey<List<String>> COMMAND_LIST = key("commands");
    public static final SettingKey<Duration> KEEP_VIOLATIONS = key("keep-violations");

    public static final SettingKey<List<String>> ALLOWED_ADDRESSES = key("advertising.allowed");
    public static final SettingKey<Integer> FLOOD_MESSAGES = key("flood.messages");
    public static final SettingKey<Duration> FLOOD_WITHIN = key("flood.within");
    public static final SettingKey<Integer> REPEAT_TIMES = key("repeat.times");
    public static final SettingKey<Duration> REPEAT_WITHIN = key("repeat.within");
    public static final SettingKey<Integer> REPEAT_SIMILARITY = key("repeat.similarity");
    public static final SettingKey<Integer> REPEAT_MIN_LETTERS = key("repeat.min-letters");
    public static final SettingKey<Integer> STRETCHED_MAX = key("stretched-letters.max");
    public static final SettingKey<Integer> CAPS_PERCENT = key("caps.percent");
    public static final SettingKey<Integer> CAPS_MIN_LETTERS = key("caps.min-letters");

    static final Duration LONGEST_WITHIN = Duration.ofMinutes(10);

    private static final Map<ProtectionRule, RuleKeys> RULES = new EnumMap<>(ProtectionRule.class);

    static {
        for (ProtectionRule rule : ProtectionRule.values()) {
            RULES.put(rule, new RuleKeys(key(rule.id() + ".enabled"), key(rule.id() + ".reaction"), key(rule.id() + ".notify-staff"),
                    key(rule.id() + ".punish.after"), key(rule.id() + ".punish.within"), key(rule.id() + ".punish.template")));
        }
    }

    private ProtectionSettings() {
    }

    public static RuleKeys of(ProtectionRule rule) {
        return RULES.get(rule);
    }

    private static <T> SettingKey<T> key(String path) {
        return SettingKey.of("chat", "chat.protection." + path);
    }

    public static List<SettingDefinition<?>> all() {
        List<SettingDefinition<?>> all = new ArrayList<>();
        all.add(toggle(ENABLED, true, "Check what players write; off switches every rule off."));
        all.add(toggle(COMMANDS, true, "Also check private messages, /me and the other commands of chat.protection.commands."));
        all.add(toggle(SIGNS, true, "Also check signs, for advertising and blocked words."));
        all.add(toggle(BOOKS, true, "Also check books, for advertising and blocked words."));
        all.add(toggle(ANVILS, true, "Also check item names given on an anvil, for advertising and blocked words."));
        all.add(SettingDefinition.builder(COMMAND_LIST, SettingTypes.STRING_LIST, CheckedCommands.DEFAULTS)
                .description("Commands that send a message, with <player> for an argument to skip and <text> for the message. "
                        + "Aliases and forms such as /minecraft:msg are recognised.")
                .validator(commands -> CheckedCommands.problem(commands))
                .build());
        all.add(SettingDefinition.builder(KEEP_VIOLATIONS, SettingTypes.DURATION, Duration.ofDays(30))
                .description("How long violations stay in the list; 0s keeps none.")
                .validator(SettingValidators.durationRange(Duration.ZERO, Duration.ofDays(3650)))
                .build());
        for (ProtectionRule rule : ProtectionRule.values()) {
            all.addAll(ruleSettings(rule));
        }
        all.add(SettingDefinition.builder(ALLOWED_ADDRESSES, SettingTypes.STRING_LIST, List.of(
                        "minecraft.net", "minecraft.wiki", "modrinth.com", "curseforge.com", "youtube.com", "youtu.be", "wikipedia.org"))
                .description("Addresses players may post, such as your own domain; also covers their subdomains and pages. "
                        + "discord.gg/myserver allows only that invite.")
                .build());
        all.add(number(FLOOD_MESSAGES, 5, 2, 50, "How many messages a player can send within chat.protection.flood.within."));
        all.add(within(FLOOD_WITHIN, Duration.ofSeconds(5), "The time chat.protection.flood.messages applies to."));
        all.add(number(REPEAT_TIMES, 3, 1, 20, "How often the same message can be sent within chat.protection.repeat.within. "
                + "Private messages count per recipient, and a message with other numbers is another one."));
        all.add(within(REPEAT_WITHIN, Duration.ofSeconds(45), "The time chat.protection.repeat.times applies to."));
        all.add(number(REPEAT_SIMILARITY, 85, 50, 100, "How much of two messages has to be the same to count as a repetition, in percent."));
        all.add(number(REPEAT_MIN_LETTERS, 5, 1, 100, "Messages with fewer letters, such as \"gg\", can be repeated."));
        all.add(number(STRETCHED_MAX, 5, 2, 50, "How often a letter can be repeated in a row; what is more gets cut off."));
        all.add(number(CAPS_PERCENT, 70, 10, 100, "The share of capital letters, in percent, from which a message counts as shouting."));
        all.add(number(CAPS_MIN_LETTERS, 10, 1, 256, "Shorter messages may be in capital letters. Names of online players do not count."));
        return List.copyOf(all);
    }

    private static List<SettingDefinition<?>> ruleSettings(ProtectionRule rule) {
        RuleKeys keys = of(rule);
        SettingValidator<Reaction> possible = reaction -> reaction == Reaction.REPLACE && !rule.canReplace()
                ? Optional.of("must be block or allow - there is nothing to replace")
                : Optional.empty();
        return List.of(
                toggle(keys.enabled(), true, "Whether the rule " + rule.id() + " is checked."),
                SettingDefinition.builder(keys.reaction(), SettingTypes.enumOf(Reaction.class), rule.defaultReaction())
                        .description("What happens to the message: block, allow" + (rule.canReplace() ? " or replace." : "."))
                        .validator(possible)
                        .build(),
                toggle(keys.notifyStaff(), rule.notifiesByDefault(), "Tell staff with universaladmin.chat.protection.notify."),
                number(keys.punishAfter(), 0, 0, 100, "Punish a player automatically after this many violations of the rule; 0 never does."),
                SettingDefinition.builder(keys.punishWithin(), SettingTypes.DURATION, Duration.ofMinutes(10))
                        .description("The time in which the violations have to happen.")
                        .validator(SettingValidators.durationRange(Duration.ofSeconds(10), Duration.ofDays(1)))
                        .build(),
                SettingDefinition.builder(keys.punishTemplate(), SettingTypes.STRING, "")
                        .description("The punishment template to use, by its id in punishment-templates.yml.")
                        .build());
    }

    private static SettingDefinition<Boolean> toggle(SettingKey<Boolean> key, boolean byDefault, String description) {
        return SettingDefinition.builder(key, SettingTypes.BOOLEAN, byDefault).description(description).build();
    }

    private static SettingDefinition<Integer> number(SettingKey<Integer> key, int byDefault, int min, int max, String description) {
        return SettingDefinition.builder(key, SettingTypes.INTEGER, byDefault).description(description)
                .validator(SettingValidators.intRange(min, max)).build();
    }

    private static SettingDefinition<Duration> within(SettingKey<Duration> key, Duration byDefault, String description) {
        return SettingDefinition.builder(key, SettingTypes.DURATION, byDefault).description(description)
                .validator(SettingValidators.durationRange(Duration.ofSeconds(1), LONGEST_WITHIN)).build();
    }
}
