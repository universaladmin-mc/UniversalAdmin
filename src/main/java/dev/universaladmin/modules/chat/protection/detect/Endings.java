package dev.universaladmin.modules.chat.protection.detect;

import java.util.Set;

/**
 * The endings of addresses {@link AddressDetector} knows, by how easily they
 * turn up in a normal sentence. Endings that are mostly file names
 * ({@code .zip}, {@code .md}, {@code .py}) are left out on purpose.
 */
final class Endings {

    enum Kind {
        /** Not a word people use: {@code com}, {@code de}, {@code eu}. */
        CLEAR,
        /** A word that may start a sentence: {@code gg}, {@code fun}, {@code live}. */
        WORDLIKE,
        /** One of the most common words of English, German, French or Spanish: {@code in}, {@code me}, {@code es}. */
        COMMON_WORD
    }

    private static final Set<String> UNMISTAKABLE = Set.of("com", "org", "eu", "xyz", "biz", "io");

    private static final Set<String> CLEAR = Set.of(
            "com", "net", "org", "de", "eu", "io", "xyz", "biz", "nl", "pl", "ru", "uk", "cz", "sk", "dk", "se", "fi", "hu",
            "ro", "pt", "tr", "jp", "kr", "cn", "au", "nz", "br", "ch", "li", "lu", "gr", "hr", "si", "rs", "bg", "ua", "lt",
            "lv", "ee", "mx", "ar", "cl", "za", "ph", "vn", "th", "sg", "hk", "tw", "il", "ae", "cc", "tk", "ml", "ga", "cf",
            "gq", "ws", "pw", "ly", "gl", "gd", "vg", "nu", "icu", "ovh", "gmbh", "berlin", "hamburg", "koeln", "bayern", "wien");

    private static final Set<String> WORDLIKE = Set.of(
            "gg", "info", "tv", "fr", "co", "dev", "app", "pro", "top", "fun", "live", "club", "online", "site", "store", "shop",
            "world", "land", "zone", "games", "game", "host", "space", "network", "link", "website", "page", "blog", "cloud",
            "tech", "team", "group", "city", "one", "red", "blue", "pink", "life", "best", "cool", "wtf", "lol", "vip", "win",
            "party", "monster", "rocks", "ninja", "studio", "systems", "digital", "media", "email", "chat", "social", "gay",
            "sex", "porn", "xxx", "casino", "bet", "poker", "mobi", "name", "art", "wiki", "tips", "support", "services", "download");

    private static final Set<String> COMMON_WORD = Set.of(
            "at", "me", "to", "it", "is", "in", "my", "us", "be", "am", "so", "do", "no", "la", "es", "im", "ca", "as", "su", "id",
            "va", "sh", "ai", "ac", "ie", "ist", "tel", "now", "here", "new", "how", "you", "er", "mu", "hm", "ma", "sa", "mc");

    private Endings() {
    }

    /** {@code null} if {@code label} is not an ending of an address. */
    static Kind kindOf(String label) {
        if (CLEAR.contains(label)) {
            return Kind.CLEAR;
        }
        if (WORDLIKE.contains(label)) {
            return Kind.WORDLIKE;
        }
        return COMMON_WORD.contains(label) ? Kind.COMMON_WORD : null;
    }

    /** Endings that stand for an address even with spaces around the dot. */
    static boolean isUnmistakable(String label) {
        return UNMISTAKABLE.contains(label);
    }
}
