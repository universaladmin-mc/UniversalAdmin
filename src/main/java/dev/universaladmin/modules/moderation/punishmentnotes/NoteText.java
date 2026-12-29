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
 *
 * <p>Except for the section sign: the game takes it and the letter behind it
 * for a colour, wherever it stands in a text, so {@code &} is shown for it,
 * like in the reason of a punishment, and an address with it is no link. The
 * stored note keeps the sign.
 */
public final class NoteText {

    private static final Pattern LINK = Pattern.compile("https://\\S+", Pattern.CASE_INSENSITIVE);
    private static final char SECTION = '\u00a7';
    /** Ends the sentence the link is in, not the link. */
    private static final String SENTENCE_END = ".,;:!?\"'>]}";

    /** A link at the end of a note must not reach into the text of the language file behind it. */
    private static final MiniMessage CLOSING_ITS_TAGS = MiniMessage.builder().strict(true).build();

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
            all = all.append(Component.text(shown(text.substring(plainFrom, found.start())))).append(link(address));
            plainFrom = found.start() + address.length();
        }
        return all.append(Component.text(shown(text.substring(plainFrom))));
    }

    /** {@code text} as far as the game can show it. */
    static String shown(String text) {
        return text.replace(SECTION, '&');
    }

    /** {@link #of} as a value for a text of the language files - with {@code MessageService.markup}. */
    public static String markup(String text) {
        return CLOSING_ITS_TAGS.serialize(of(text));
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
        if (address.indexOf(SECTION) >= 0) {
            return false;
        }
        try {
            URI uri = new URI(address);
            return uri.getHost() != null && uri.getUserInfo() == null;
        } catch (URISyntaxException e) {
            return false;
        }
    }
}
