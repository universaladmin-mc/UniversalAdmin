package dev.universaladmin.modules.moderation.punishmentnotes;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.event.ClickEvent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextDecoration;
import net.kyori.adventure.text.minimessage.MiniMessage;

/**
 * The text of a note for the chat: as it was typed, with its links to click.
 * A link always shows where it leads - the game asks before it opens one, and
 * the server itself never does. Only {@code https://} becomes a link, and not
 * an address that pretends to be another one
 * ({@code https://youtube.com@example.com}).
 */
public final class NoteText {

    private static final Pattern LINK = Pattern.compile("https://\\S+", Pattern.CASE_INSENSITIVE);
    /** Ends the sentence the link is in, not the link. */
    private static final String SENTENCE_END = ".,;:!?\"'>]}";

    private NoteText() {
    }

    public static Component of(String text) {
        Component all = Component.empty();
        Matcher found = LINK.matcher(text);
        int plainFrom = 0;
        while (found.find()) {
            String address = withoutSentenceEnd(found.group());
            if (!leadsWhereItSays(address)) {
                continue;
            }
            all = all.append(Component.text(text.substring(plainFrom, found.start()))).append(link(address));
            plainFrom = found.start() + address.length();
        }
        return all.append(Component.text(text.substring(plainFrom)));
    }

    /** {@link #of} as a value for a text of the language files - with {@code MessageService.markup}. */
    public static String markup(String text) {
        return MiniMessage.miniMessage().serialize(of(text));
    }

    private static Component link(String address) {
        return Component.text(address, NamedTextColor.AQUA, TextDecoration.UNDERLINED)
                .clickEvent(ClickEvent.openUrl(address))
                .hoverEvent(Component.text(address, NamedTextColor.GRAY));
    }

    private static String withoutSentenceEnd(String address) {
        String link = address;
        while (!link.isEmpty() && (SENTENCE_END.indexOf(link.charAt(link.length() - 1)) >= 0 || closesTheSentence(link))) {
            link = link.substring(0, link.length() - 1);
        }
        return link;
    }

    /** "(see https://example.com)", but not ".../Creeper_(Minecraft)". */
    private static boolean closesTheSentence(String link) {
        return link.endsWith(")")
                && link.chars().filter(letter -> letter == ')').count() > link.chars().filter(letter -> letter == '(').count();
    }

    /** Java reads no host from an address with letters that only look like others, so those stay plain text, too. */
    private static boolean leadsWhereItSays(String address) {
        try {
            URI uri = new URI(address);
            return uri.getHost() != null && uri.getUserInfo() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
