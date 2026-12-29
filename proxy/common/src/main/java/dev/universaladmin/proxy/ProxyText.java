package dev.universaladmin.proxy;

import java.util.Set;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.minimessage.MiniMessage;
import net.kyori.adventure.text.minimessage.tag.Tag;
import net.kyori.adventure.text.minimessage.tag.resolver.TagResolver;

/** The MiniMessage texts of the config and the database. */
final class ProxyText {

    private static final TagResolver NOT_ON_SCREENS = TagResolver.resolver(
            Set.of("click", "hover", "selector", "sel", "score", "nbt", "data"), (arguments, context) -> Tag.styling());

    private ProxyText() {
    }

    /**
     * MiniMessage throws on the old colour codes with a section sign. Such a
     * text must still refuse a login - the codes then show up as {@code &c}.
     * None of these texts can be clicked, and one tag the game does not
     * accept would cost the whole screen. So clicks, hovers and the tags that
     * need a server are left out.
     */
    static Component render(String text, TagResolver... placeholders) {
        return MiniMessage.miniMessage().deserialize(text.replace('\u00a7', '&'), TagResolver.resolver(TagResolver.resolver(placeholders), NOT_ON_SCREENS));
    }

    /** Text to show as it is inside a MiniMessage string. */
    static String plain(String text) {
        return MiniMessage.miniMessage().escapeTags(String.valueOf(text));
    }
}
