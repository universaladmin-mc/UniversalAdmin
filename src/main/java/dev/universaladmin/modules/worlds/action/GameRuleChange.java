package dev.universaladmin.modules.worlds.action;

import java.util.Locale;
import java.util.Optional;
import org.bukkit.GameRule;

/**
 * What somebody typed for a game rule, checked before the server sees it.
 * The server itself is no help there: anything it cannot read becomes
 * {@code false} or {@code 0} and counts as set.
 *
 * @param rule  the rule's name on this Minecraft version
 * @param value the value in the form the server reads; {@code null} if the rule cannot have it
 */
record GameRuleChange(String rule, String value) {

    /** Empty if this Minecraft version has no such rule. */
    static Optional<GameRuleChange> of(String name, String value) {
        String asked = name.trim();
        GameRule<?> rule = byName(asked);
        if (rule == null) {
            // Minecraft 1.21.11 renamed keepInventory to keep_inventory - the old spelling still works here.
            asked = underscored(asked);
            rule = byName(asked);
        }
        return rule == null ? Optional.empty() : Optional.of(new GameRuleChange(asked, checked(rule.getType(), value)));
    }

    @SuppressWarnings({"deprecation", "removal"})
    private static GameRule<?> byName(String name) {
        return name.isEmpty() ? null : GameRule.getByName(name);
    }

    static String underscored(String name) {
        return name.replaceAll("([a-z])([A-Z])", "$1_$2").toLowerCase(Locale.ROOT);
    }

    static String checked(Class<?> type, String value) {
        String typed = value == null ? "" : value.trim();
        if (type == Boolean.class) {
            String lower = typed.toLowerCase(Locale.ROOT);
            return lower.equals("true") || lower.equals("false") ? lower : null;
        }
        if (type == Integer.class) {
            try {
                return Integer.toString(Integer.parseInt(typed));
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return typed.isEmpty() ? null : typed;
    }
}
