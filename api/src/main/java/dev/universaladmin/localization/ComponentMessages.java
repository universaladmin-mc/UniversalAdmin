package dev.universaladmin.localization;

import java.util.regex.Pattern;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;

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

    private ComponentMessages() {
    }

    /**
     * Also accepts the old {@code \u00a7c} colour codes, which MiniMessage
     * refuses with an exception: a server owner who puts one into a text must
     * get a coloured text, not a kick message that never kicks.
     */
    public static Component render(String resolvedText) {
        return MiniMessage.miniMessage().deserialize(
                resolvedText.indexOf(SECTION) < 0 ? resolvedText : withoutLegacyCodes(resolvedText));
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
