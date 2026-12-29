package dev.universaladmin.modules.server;

import com.google.gson.Gson;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.Style;
import net.kyori.adventure.text.serializer.gson.GsonComponentSerializer;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * How this server looks in a server list while it is in maintenance: the
 * first two lines of the screen that refused players get, so that both say
 * the same, and a word instead of the player count. A screen of one line is
 * followed by a line from the language file, in the server's language - who
 * asks is not known. Both lines come from there while nobody has set a
 * message: what refused players read then is a sentence, not a title.
 *
 * <p>If the game does not accept a text, the server sends no answer at all
 * and looks as if it was off. So links and the like, which nobody can click
 * there, are left out, and a text that is too long is cut.
 *
 * <p>Answers from memory, on any thread.
 */
public final class MaintenanceServerListEntry {

    private static final MessageKey TITLE = MessageKey.of("server.server-list.line-1");
    private static final MessageKey BELOW = MessageKey.of("server.server-list.line-2");
    private static final MessageKey INSTEAD_OF_COUNT = MessageKey.of("server.server-list.instead-of-player-count");

    /**
     * An answer has room for 32,767 characters, and up to 22,000 of them are
     * the server's icon. Two lines with a colour for every letter stay well
     * below this.
     */
    private static final int LONGEST_TEXT = 8_000;
    /** More than fits into a line of the server list. */
    private static final int LETTERS_OF_A_LINE = 150;

    /** @param insteadOfCount plain text: the game shows it in red */
    public record Entry(Component text, String insteadOfCount) {
    }

    private final MaintenanceService maintenance;
    private final SettingsService settings;
    private final MessageService messages;

    public MaintenanceServerListEntry(MaintenanceService maintenance, SettingsService settings, MessageService messages) {
        this.maintenance = maintenance;
        this.settings = settings;
        this.messages = messages;
    }

    /** Empty without maintenance, and while {@link CoreSettings#MAINTENANCE_SERVER_LIST} is off. */
    public Optional<Entry> current() {
        if (!maintenance.current().enabled() || !settings.get(CoreSettings.MAINTENANCE_SERVER_LIST)) {
            return Optional.empty();
        }
        String message = maintenance.kickMessage(MaintenanceScope.SERVER);
        List<Component> screen = message.equals(messages.get(DefaultMaintenanceService.AT_THE_DOOR))
                ? List.of()
                : linesWithText(ComponentMessages.renderScreen(message));
        Component first = !screen.isEmpty() ? screen.get(0) : fromLanguageFile(TITLE);
        Component second = screen.size() > 1 ? screen.get(1) : fromLanguageFile(BELOW);
        Component text = below(first, second);
        return Optional.of(new Entry(
                length(text) <= LONGEST_TEXT ? text : below(Component.text(beginning(first)), Component.text(beginning(second))),
                beginning(fromLanguageFile(INSTEAD_OF_COUNT))));
    }

    private Component fromLanguageFile(MessageKey key) {
        return ComponentMessages.renderScreen(messages.get(key));
    }

    private static Component below(Component first, Component second) {
        return Component.empty().append(first).append(Component.newline()).append(second);
    }

    /** As it is sent, or a little more: some versions of the game write "<" and the like with six characters. */
    private static int length(Component text) {
        return new Gson().toJson(GsonComponentSerializer.gson().serializeToTree(text)).length();
    }

    private static String beginning(Component text) {
        return PlainTextComponentSerializer.plainText().serialize(text).codePoints().limit(LETTERS_OF_A_LINE)
                .collect(StringBuilder::new, StringBuilder::appendCodePoint, StringBuilder::append).toString();
    }

    private static List<Component> linesWithText(Component text) {
        List<Component> lines = new ArrayList<>(List.of(Component.empty()));
        split(text, Style.empty(), lines);
        return lines.stream().filter(line -> !PlainTextComponentSerializer.plainText().serialize(line).isBlank()).toList();
    }

    /** Appends {@code part} to the last of {@code lines}, and starts a new one at every line break; the colours stay. */
    private static void split(Component part, Style inherited, List<Component> lines) {
        Style style = part.style().merge(inherited, Style.Merge.Strategy.IF_ABSENT_ON_TARGET);
        if (part instanceof TextComponent text) {
            String[] pieces = text.content().split("\n", -1);
            for (int i = 0; i < pieces.length; i++) {
                if (i > 0) {
                    lines.add(Component.empty());
                }
                if (!pieces[i].isEmpty()) {
                    append(lines, Component.text(pieces[i], style));
                }
            }
        } else {
            append(lines, part.children(List.of()).style(style));
        }
        part.children().forEach(child -> split(child, style, lines));
    }

    private static void append(List<Component> lines, Component part) {
        lines.set(lines.size() - 1, lines.get(lines.size() - 1).append(part));
    }
}
