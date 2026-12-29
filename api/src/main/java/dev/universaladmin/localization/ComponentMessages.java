package dev.universaladmin.localization;

import java.net.URI;
import java.net.URISyntaxException;
import java.util.Set;
import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.Context;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.ArgumentQueue;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;
import net.kyori.adventure.text.minimessage.tag.standard.StandardTags;

/**
 * Turns a resolved {@link MessageService} string into an Adventure
 * {@link Component} for sending to a Bukkit {@code CommandSender}/{@code Player}.
 *
 * <p>Deliberately separate from {@link MessageService} itself: the service
 * returns plain {@code String}s (parameter-substituted, but still containing
 * any MiniMessage markup the template used, e.g. {@code "<red>..."}) so the
 * same resolved text is reusable by a future web client, which would parse
 * that markup into HTML/CSS instead of an Adventure {@code Component} - see
 * docs/architecture/web-future.md. Only the in-game frontend (GUI, commands)
 * needs this class.
 *
 * <p><b>Caution with untrusted input:</b> this renders whatever string it's
 * given as MiniMessage markup. Hand player-written text to
 * {@link MessageService#get} as an argument - it is escaped there (ADR 0012) -
 * and never put it into the string yourself.
 */
public final class ComponentMessages {

    private static final char SECTION = '\u00a7';
    private static final Pattern HEX = Pattern.compile("(?i)\u00a7x((?:\u00a7[0-9a-f]){6})");
    private static final Pattern CODE = Pattern.compile("(?i)\u00a7([0-9a-fk-or])");

    /** What {@code <head:...>} takes: a name, an id or the path of a texture. */
    private static final Pattern PLAYER = Pattern.compile("[!-~&&[^/]]{1,16}|\\p{XDigit}{8}(-\\p{XDigit}{4}){3}-\\p{XDigit}{12}|.*/.*");

    private static final TagResolver CHECKED_LINKS = TagResolver.resolver("click", ComponentMessages::clickIfAccepted);
    private static final TagResolver FOR_SCREENS = TagResolver.resolver(
            TagResolver.resolver(Set.of("click", "hover", "selector", "sel", "score", "nbt", "data"), (arguments, context) -> Tag.styling()),
            new HeadsOfNobody());

    private ComponentMessages() {
    }

    /**
     * Also accepts the old {@code \u00a7c} colour codes, which MiniMessage
     * refuses with an exception: a server owner who puts one into a text must
     * get a coloured text, not a kick message that never kicks.
     *
     * <p>A link whose address the game does not accept ({@code
     * <click:open_url:'https://example.com/ban appeal'>}) stays as text that
     * cannot be clicked: with it the whole message would be lost.
     */
    public static Component render(String resolvedText) {
        return deserialize(resolvedText, CHECKED_LINKS);
    }

    /**
     * {@link #render} for a screen a player is disconnected with. Nothing can
     * be clicked there, and one tag the game does not accept would cost the
     * whole screen with the reason on it. So clicks, hovers and the tags that
     * need a running game ({@code <selector:...>}, {@code <score:...>},
     * {@code <nbt:...>}) are left out; what is between them stays. So is a
     * {@code <head:...>} with a name no player can have.
     *
     * @since 2.5
     */
    public static Component renderScreen(String resolvedText) {
        return deserialize(resolvedText, FOR_SCREENS);
    }

    private static Component deserialize(String text, TagResolver instead) {
        return MiniMessage.miniMessage().deserialize(text.indexOf(SECTION) < 0 ? text : withoutLegacyCodes(text), instead);
    }

    private static Tag clickIfAccepted(ArgumentQueue arguments, Context context) {
        if (arguments.hasNext() && "open_url".equals(arguments.pop().lowerValue()) && arguments.hasNext()
                && !isWebAddress(arguments.pop().value())) {
            return Tag.styling();
        }
        arguments.reset();
        return StandardTags.clickEvent().resolve("click", arguments, context);
    }

    private static boolean isWebAddress(String address) {
        try {
            String scheme = new URI(address).getScheme();
            return "https".equalsIgnoreCase(scheme) || "http".equalsIgnoreCase(scheme);
        } catch (URISyntaxException e) {
            return false;
        }
    }

    /**
     * Drops a {@code <head:...>} the game refuses. All others are left to
     * MiniMessage, which knows the tag with Minecraft 1.21.9 and newer.
     */
    private static final class HeadsOfNobody implements TagResolver {

        @Override
        public boolean has(String name) {
            return "head".equals(name);
        }

        @Override
        public Tag resolve(String name, ArgumentQueue arguments, Context context) {
            if (!has(name) || !arguments.hasNext()) {
                return null;
            }
            String player = arguments.pop().value();
            arguments.reset();
            return PLAYER.matcher(player).matches() ? null : Tag.styling();
        }
    }

    private static String withoutLegacyCodes(String text) {
        String hexDone = HEX.matcher(text).replaceAll(match ->
                "<reset><#" + match.group(1).replace(String.valueOf(SECTION), "") + ">");
        return CODE.matcher(hexDone).replaceAll(match -> tag(match.group(1).charAt(0))).replace(String.valueOf(SECTION), "");
    }

    /** A colour also ends bold, italic, ... - as it does in the old format. */
    private static String tag(char code) {
        return switch (Character.toLowerCase(code)) {
            case '0' -> "<reset><black>";
            case '1' -> "<reset><dark_blue>";
            case '2' -> "<reset><dark_green>";
            case '3' -> "<reset><dark_aqua>";
            case '4' -> "<reset><dark_red>";
            case '5' -> "<reset><dark_purple>";
            case '6' -> "<reset><gold>";
            case '7' -> "<reset><gray>";
            case '8' -> "<reset><dark_gray>";
            case '9' -> "<reset><blue>";
            case 'a' -> "<reset><green>";
            case 'b' -> "<reset><aqua>";
            case 'c' -> "<reset><red>";
            case 'd' -> "<reset><light_purple>";
            case 'e' -> "<reset><yellow>";
            case 'f' -> "<reset><white>";
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            default -> "<reset>";
        };
    }
}
