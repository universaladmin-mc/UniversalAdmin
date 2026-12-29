package dev.universaladmin.modules.server;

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
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/**
 * How this server looks in a server list while it is in maintenance: the
 * first two lines of the screen that refused players get, so that both say
 * the same, and a word instead of the player count. A screen of one line is
 * followed by a line from the language file, in the server's language - who
 * asks is not known.
 *
 * <p>Answers from memory, on any thread.
 */
public final class MaintenanceServerListEntry {

    private static final MessageKey TITLE = MessageKey.of("server.server-list.line-1");
    private static final MessageKey BELOW = MessageKey.of("server.server-list.line-2");
    private static final MessageKey INSTEAD_OF_COUNT = MessageKey.of("server.server-list.instead-of-player-count");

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
        List<Component> screen = linesWithText(ComponentMessages.render(maintenance.kickMessage(MaintenanceScope.SERVER)));
        Component first = !screen.isEmpty() ? screen.get(0) : ComponentMessages.render(messages.get(TITLE));
        Component second = screen.size() > 1 ? screen.get(1) : ComponentMessages.render(messages.get(BELOW));
        return Optional.of(new Entry(
                Component.empty().append(first).append(Component.newline()).append(second),
                PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(messages.get(INSTEAD_OF_COUNT)))));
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
