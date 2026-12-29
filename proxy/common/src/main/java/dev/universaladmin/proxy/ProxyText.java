package dev.universaladmin.proxy;

import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** The MiniMessage texts of the config and the database. */
final class ProxyText {

    private ProxyText() {
    }

    /**
     * MiniMessage throws on the old colour codes with a section sign. Such a
     * text must still refuse a login - the codes then show up as {@code &c}.
     */
    static Component render(String text, TagResolver... placeholders) {
        return MiniMessage.miniMessage().deserialize(text.replace('\u00a7', '&'), placeholders);
    }

    /** Text to show as it is inside a MiniMessage string. */
    static String plain(String text) {
        return MiniMessage.miniMessage().escapeTags(String.valueOf(text));
    }
}
