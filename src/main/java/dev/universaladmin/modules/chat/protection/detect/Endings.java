package dev.universaladmin.modules.chat.protection.detect;

import java.util.Set;

/**
 * The endings of addresses {@link AddressDetector} knows, by how easily they
 * turn up in a normal sentence. Endings that are mostly file names
 * ({@code .zip}, {@code .md}, {@code .py}) are left out on purpose.
 */
final class Endings {

    enum Kind {
        /** Not a word people use: {@code com}, {@code de}, {@code org}. */
        CLEAR,
        /** What people call a country or a region: {@code uk}, {@code eu}, {@code ch}. */
        COUNTRY,
        /** Also a word or an abbreviation in some language: {@code si}, {@code io}, {@code tk}, {@code lt}. */
        SHORT_WORD,
        /** A word that may start a sentence: {@code gg}, {@code fun}, {@code live}. */
        WORDLIKE,
        /** One of the most common words of English, German, French or Spanish: {@code in}, {@code me}, {@code es}. */
        COMMON_WORD
    }

    private static final Set<String> UNMISTAKABLE = Set.of("com", "org", "eu", "xyz", "biz");

    private static final Set<String> CLEAR = Set.of(
            "com", "net", "org", "de", "xyz", "biz", "cf", "gq", "ly", "icu", "ovh", "gmbh");

    private static final Set<String> COUNTRY = Set.of(
            "eu", "nl", "pl", "ru", "uk", "cz", "sk", "ch", "gr", "ua", "jp", "kr", "cn", "nz", "mx", "cl", "vn", "sg", "hk", "ae");

    private static final Set<String> SHORT_WORD = Set.of(
            "io", "tk", "cc", "pw", "li", "si", "se", "il", "au", "nu", "ee", "dk", "fi", "hu", "ro", "pt", "tr", "br", "lu", "hr",
            "rs", "bg", "lt", "lv", "ar", "za", "ph", "th", "tw", "ml", "ga", "ws", "vg");

    private static final Set<String> WORDLIKE = Set.of(
            "gg", "info", "tv", "fr", "co", "dev", "app", "pro", "top", "fun", "live", "club", "online", "site", "store", "shop",
            "world", "land", "zone", "games", "game", "host", "space", "network", "link", "website", "page", "blog", "cloud",
            "tech", "team", "group", "city", "one", "red", "blue", "pink", "life", "best", "cool", "wtf", "lol", "vip", "win",
            "party", "monster", "rocks", "ninja", "studio", "systems", "digital", "media", "email", "chat", "social", "gay",
            "sex", "porn", "xxx", "casino", "bet", "poker", "mobi", "name", "art", "wiki", "tips", "support", "services", "download",
            "gl", "gd", "berlin", "hamburg", "koeln", "bayern", "wien");

    private static final Set<String> COMMON_WORD = Set.of(
            "at", "me", "to", "it", "is", "in", "my", "us", "be", "am", "so", "do", "no", "la", "es", "im", "ca", "as", "su", "id",
            "va", "sh", "ai", "ac", "ie", "ist", "tel", "now", "here", "new", "how", "you", "er", "mu", "hm", "ma", "sa", "mc");

    /** Where nearly every address is somebody's free server: {@code name.aternos.me}. */
    private static final Set<String> FREE_HOSTS = Set.of("aternos.me", "exaroton.me", "minehut.gg", "falixsrv.me", "ploudos.me", "ply.gg",
            "joinmc.link", "e4mc.link", "apexmc.co", "ngrok.io");

    private Endings() {
    }

    /** {@code null} if {@code label} is not an ending of an address. */
    static Kind kindOf(String label) {
        if (CLEAR.contains(label)) {
            return Kind.CLEAR;
        }
        if (COUNTRY.contains(label)) {
            return Kind.COUNTRY;
        }
        if (SHORT_WORD.contains(label)) {
            return Kind.SHORT_WORD;
        }
        if (WORDLIKE.contains(label)) {
            return Kind.WORDLIKE;
        }
        return COMMON_WORD.contains(label) ? Kind.COMMON_WORD : null;
    }

    static boolean isFreeHost(String name, String ending) {
        return FREE_HOSTS.contains(name + "." + ending);
    }

    /** Endings that stand for an address even with spaces around the dot. */
    static boolean isUnmistakable(String label) {
        return UNMISTAKABLE.contains(label);
    }
}
