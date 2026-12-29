package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import org.bukkit.Bukkit;

/**
 * What would happen to a message with a text, from a player who has to follow
 * every rule - for {@code /admin filter test} and "Try a text" in the menu.
 */
public final class TextTrial {

    /** One line of the answer. */
    public record Line(String key, List<Object> args) {
    }

    private final ChatProtection protection;
    private final ProtectionTexts texts;
    private final MessageService messages;

    public TextTrial(ChatProtection protection, ProtectionTexts texts, MessageService messages) {
        this.protection = protection;
        this.texts = texts;
        this.messages = messages;
    }

    public List<Line> of(String text) {
        return of(text, ProtectionListener.onlineNames(Bukkit.getOnlinePlayers()));
    }

    List<Line> of(String text, Set<String> playerNames) {
        List<Line> lines = new ArrayList<>();
        List<ChatProtection.Explanation> explanations = protection.explain(text, playerNames);
        if (explanations.isEmpty()) {
            add(lines, "test-nothing");
        } else {
            add(lines, "test", text);
        }
        for (ChatProtection.Explanation explanation : explanations) {
            Object found = MessageService.markup(messages.get(
                    MessageKey.of("chat.protection.rule." + explanation.rule().id() + ".found"), explanation.detail()));
            add(lines, explanation.enabled() ? "test-hit" : "test-hit-off",
                    texts.name(explanation.rule()), found, texts.reaction(explanation.rule()));
            if (explanation.enabled() && explanation.reaction() == Reaction.REPLACE) {
                add(lines, "test-result", explanation.result());
            }
        }
        if (!protection.enabled() && !explanations.isEmpty()) {
            add(lines, "test-off");
        }
        add(lines, "test-history", texts.name(ProtectionRule.REPEAT), texts.name(ProtectionRule.FLOOD));
        return lines;
    }

    private static void add(List<Line> lines, String key, Object... args) {
        lines.add(new Line("commands.filter." + key, List.of(args)));
    }
}
