package dev.universaladmin.localization;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Old colour codes ({@code §c}, {@code §l}, {@code §x§f§f§0§0§0§0}) in text
 * somebody typed or put into {@code config.yml}, as the MiniMessage tags
 * that mean the same. MiniMessage does not ignore such a code, it throws -
 * which would swallow the whole message, and with it whatever the message
 * was part of: a login that should have been refused, a broadcast nobody
 * sees.
 */
public final class LegacyCodes {

    private static final Pattern HEX = Pattern.compile("(?i)§x((?:§[0-9a-f]){6})");
    private static final Pattern CODE = Pattern.compile("(?i)§([0-9a-fk-or])");
    private static final String[] COLOURS = {"black", "dark_blue", "dark_green", "dark_aqua", "dark_red", "dark_purple", "gold", "gray",
            "dark_gray", "blue", "green", "aqua", "red", "light_purple", "yellow", "white"};

    private LegacyCodes() {
    }

    /** {@code text} without any {@code §} - safe to render as MiniMessage; unchanged if it has none. */
    public static String toMiniMessage(String text) {
        if (text == null || text.indexOf('§') < 0) {
            return text;
        }
        String withHex = HEX.matcher(text).replaceAll(match -> "<reset><#" + match.group(1).replace("§", "") + ">");
        return CODE.matcher(withHex).replaceAll(match -> Matcher.quoteReplacement(tag(Character.toLowerCase(match.group(1).charAt(0)))))
                .replace("§", "");
    }

    /** As in the old format, a colour also ends bold, italic and the like. */
    private static String tag(char code) {
        return switch (code) {
            case 'k' -> "<obfuscated>";
            case 'l' -> "<bold>";
            case 'm' -> "<strikethrough>";
            case 'n' -> "<underlined>";
            case 'o' -> "<italic>";
            case 'r' -> "<reset>";
            default -> "<reset><" + COLOURS[Character.digit(code, 16)] + ">";
        };
    }
}
