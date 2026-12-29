package dev.universaladmin.modules.worlds.action;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import org.bukkit.GameRule;

/** Game rules as arguments of a text. */
@SuppressWarnings({"deprecation", "removal"})
public final class GameRuleTexts {

    private GameRuleTexts() {
    }

    /** What the game calls the rule, in the reader's language. */
    public static Object name(String rule) {
        GameRule<?> known = GameRule.getByName(rule);
        return known == null ? rule : MessageService.markup("<lang_or:'" + known.translationKey() + "':'" + rule + "'>");
    }

    /** "on" and "off" in the reader's language instead of true and false; a number stays one. */
    public static Object readable(String value) {
        return switch (String.valueOf(value)) {
            case "true" -> MessageKey.of("gui.on");
            case "false" -> MessageKey.of("gui.off");
            default -> String.valueOf(value);
        };
    }
}
