package dev.universaladmin.modules.chat.protection.detect;

import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * Words {@link AddressDetector} knows to tell a forgotten space ("kommt auf
 * spawn.shop ist offen") from an address ("kommt auf example.shop"). Folded
 * like a message: lower case, "ss" for "ß", umlauts kept.
 */
final class ChatWords {

    /** What stands right before an address: "ip: example.fun", "join example.me". */
    static final Set<String> ANNOUNCING = Set.of("join", "joint", "visit", "besuch", "besucht", "connect", "ip", "ips",
            "adresse", "address", "addy", "website", "webseite", "homepage", "discord", "dc", "invite", "einladung", "link", "url", "domain");
    /** These only together with one of the {@link #PREPOSITIONS}: "kommt auf example.fun". */
    static final Set<String> VERBS = Set.of("komm", "kommt", "komme", "geh", "geht", "gehe", "spiel", "spielt", "schau", "schaut",
            "go", "play", "check", "come");
    static final Set<String> PREPOSITIONS = Set.of("auf", "on", "to", "out");
    /** Right before a name they make it a thing and not an address: "kommt auf die insel.fun mit uns". */
    static final Set<String> OF_THINGS = Set.of("the", "a", "der", "die", "das", "den", "dem", "ein", "eine", "einen", "einem", "einer",
            "my", "our", "your", "mein", "meine", "meinen", "meinem", "meiner", "unser", "unsere", "unseren", "unserem", "unserer", "dein", "deine",
            "deinen", "deinem", "deiner");
    /** What may be between the announcement and the address: "ip ist example.fun", "join our server example.fun". */
    static final Set<String> BETWEEN = Set.of("ist", "is", "lautet", "heisst", "mein", "meine", "meinen", "meinem", "unser", "unsere",
            "unseren", "unserem", "my", "our", "new", "neue", "neuen", "neuer", "the", "den", "dem", "der", "die", "server", "auf", "on",
            "to", "for", "für", "zu", "zum", "at", "von", "vom", "hier", "here", "alle", "all", "mal", "jetzt", "now");

    /** How a sentence goes on after its first word: "shop ist offen", "team rot", "live event", "tk war". */
    static final Set<String> GOING_ON = Set.of("ist", "is", "sind", "are", "war", "was", "waren", "were", "wird", "will", "hat", "has",
            "haben", "have", "startet", "starts", "started", "beginnt", "begins", "fehlt", "missing", "braucht", "needs", "need", "sucht",
            "geht", "goes", "läuft", "laeuft", "runs", "running", "macht", "kann", "can", "rot", "red", "blau", "blue", "grün", "green",
            "gelb", "yellow", "event", "events", "stream", "haus", "house", "offen", "open", "zu", "closed", "voll", "full", "auch", "too");

    /** Right before a name they make it an address: "mein server: example.li". */
    static final Set<String> SERVERS = Set.of("server", "servers", "serverip", "smp");
    /** Like {@link #SERVERS}, but only for four numbers: "203.0.113.5 port 25570". A game may be called "example.io". */
    static final Set<String> AROUND_NUMBERS = Set.of("port", "play", "spiel", "spielt");

    /** After "de": Spanish and French say "de nada", "de rien". */
    static final Set<String> AFTER_DE = Set.of("nada", "rien", "acuerdo", "verdad", "nuevo", "nouveau", "quoi", "toute", "toutes", "toda",
            "todo", "la", "le", "los", "las", "les", "el", "mi", "mis", "tu", "tus", "ton", "mon", "ma", "sa", "que", "qui", "donde",
            "un", "una", "une", "uno", "unos", "unas", "quien", "parte", "momento");
    /** After "net", which is "nicht" in half of Germany: "funktioniert.net schlecht", "net so schlimm". */
    static final Set<String> AFTER_NET = Set.of("schlecht", "schlimm", "gut", "so", "mehr", "wirklich", "richtig", "ganz", "viel", "genug",
            "immer", "mal", "bei", "da", "zu", "wahr", "der", "die", "das", "den", "dem", "ein", "eine", "einen", "ich", "du", "er", "sie", "es", "wir",
            "ihr", "mir", "dir", "euch", "schon", "nur", "nochmal", "gleich", "lang", "lange", "normal", "dass", "wenn", "weil", "nett");

    /** Files, not addresses, although they end like one. */
    static final Set<String> FILES = Set.of("asp.net", "vb.net", "ado.net", "java.net", "java.io", "socket.io", "main.rs", "lib.rs", "mod.rs",
            "build.rs", "test.rs", "script.pl", "main.pl", "index.pl", "test.pl");

    /** Codes of languages and countries: "DE/EN?" is a question and not a page. */
    static final Set<String> CODES = Set.of("de", "en", "at", "ch", "fr", "es", "it", "nl", "pl", "pt", "ru", "tr", "uk", "us", "eu", "cz",
            "se", "dk", "no", "fi", "ger", "eng", "deu", "aut", "sui");

    /** What follows "gg/" when it is not an invite. */
    static final Set<String> AFTER_GG = Set.of("wp", "ez", "gl", "hf", "gg", "ggs", "nt", "ty", "glhf", "rip", "lol", "gw", "bb", "bye", "re");

    /**
     * Words people write before a full stop, and nobody's server. Before an
     * ending that is a word itself they are never an address, before the
     * others only as a link.
     */
    private static final Set<String> ORDINARY = Set.of(
            // yes, no, thanks, hello, bye
            "ja", "jo", "jup", "jap", "nein", "ne", "nee", "nö", "noe", "ok", "oke", "okay", "okey", "okee", "kk", "k", "danke", "thx", "ty", "bitte",
            "hallo", "hi", "hey", "hej", "moin", "servus", "tschüss", "tschau", "ciao", "bye", "bb", "cu", "yes", "yeah", "yep", "yup", "no", "nope", "nah",
            "sure", "thanks", "thank", "please", "pls", "plz", "hello", "welcome", "sorry", "sry", "np", "hola", "gracias", "vale", "claro", "salut",
            "merci", "oui", "non", "bonjour", "grazie", "prego", "bene", "obrigado", "sim", "nao", "hoi", "tak", "nie", "nej",
            // short for something
            "gg", "ggs", "wp", "ez", "gl", "hf", "gn", "gm", "afk", "brb", "lol", "lmao", "rofl", "xd", "omg", "wtf", "idk", "imo", "btw", "rip", "op",
            "vllt", "vlt", "evtl", "bzw", "usw", "etc", "tk", "cc", "pw", "pvp", "pve", "tpa", "tp", "xp", "dia", "dias", "mb", "nt", "nvm", "fr", "rn",
            // how it was
            "gut", "guter", "gutes", "super", "geil", "nice", "cool", "toll", "krass", "mega", "schön", "schade", "mist", "kurz", "lang", "lange", "wenig", "langsam", "schnell", "net", "ned", "aa", "egal", "genau", "stimmt", "klar",
            "richtig", "falsch", "fertig", "kaputt", "leer", "voll", "offen", "zu", "aus", "an", "weg", "da", "hier", "dort", "gleich", "bald", "jetzt",
            "heute", "morgen", "gestern", "später", "spaeter", "vorbei", "fun", "good", "great", "bad", "awesome", "best", "done", "ready", "full",
            "empty", "open", "closed", "here", "there", "now", "later", "soon", "today", "tomorrow", "tonight", "yesterday", "again", "back", "over", "out",
            "well", "one", "true", "right", "wrong", "easy", "hard",
            // small words
            "ich", "du", "er", "sie", "es", "wir", "ihr", "mir", "dir", "mich", "dich", "uns", "euch", "ihm", "ihn", "wer", "wie", "was", "wo", "wann",
            "warum", "wieso", "der", "die", "das", "den", "dem", "ein", "eine", "einen", "mein", "meine", "dein", "ist", "is", "sind", "war", "bin", "bist",
            "hab", "habe", "hat", "haben", "geht", "ging", "gehts", "kann", "kannst", "will", "willst", "weiss", "glaub", "denke", "mach", "macht", "machen",
            "komm", "kommt", "komme", "kommen", "gehe", "gehen", "warte", "warten", "schau", "such", "suche", "brauche", "gar", "noch", "doch", "auch", "nur",
            "dann", "danach", "sonst", "wieder", "immer", "weh", "los", "moment", "leider", "vielleicht", "eigentlich", "natürlich", "raus", "rein",
            "funktioniert", "klappt", "läuft", "laeuft", "passt", "reicht", "hilft", "gibts", "sehen", "sein", "bleibt", "bleiben", "schlafen", "essen",
            "schon", "mal", "so", "nicht", "nichts", "alles", "alle", "viel", "mehr", "online", "offline", "dabei", "vergessen", "helfen", "gesagt",
            "i", "you", "he", "she", "it", "we", "they", "me", "him", "her", "us", "them", "who", "how", "what", "where", "when", "why", "the", "this", "that",
            "my", "your", "our", "are", "were", "am", "im", "do", "does", "did", "go", "going", "come", "coming", "wait", "look", "see", "know",
            "from", "region", "country", "works", "working", "worked", "broken", "stuck", "found", "though", "tho", "maybe", "never", "always",
            "all", "more", "not", "too", "in", "on", "at", "up", "down", "dead", "se", "si", "va",
            // the game
            "spawn", "base", "basis", "farm", "haus", "house", "home", "shop", "shops", "markt", "market", "stadt", "city", "dorf", "village", "turm",
            "tower", "mine", "mines", "nether", "end", "ende", "portal", "welt", "world", "server", "servers", "team", "teams", "game", "games", "match",
            "fight", "round", "runde", "spiel", "event", "arena", "lobby", "hub", "kasse", "kiste", "kisten", "chest", "win", "won", "gewonnen", "verloren",
            "lost", "played", "gespielt", "guys", "leute", "bro", "bruder", "digga", "alter", "admin", "mod", "map", "chat", "voice", "stream",
            "insel", "island", "clan", "clans", "gruppe", "gilde", "guild", "plot", "plots", "grundstück", "warp", "warps", "dungeon", "boss",
            // Dutch, Polish, Spanish
            "klaar", "goed", "mooi", "leuk", "bedankt", "nou", "even", "siema", "elo", "dobra", "dzieki", "vamos", "amigo", "bueno", "listo", "adios",
            "rot", "blau", "grün", "gelb", "red", "blue", "green", "yellow", "pink", "orange", "schwarz", "black", "white",
            "links", "rechts", "left", "oben", "unten", "deutsch", "englisch", "german", "english", "deutschland", "berlin", "hamburg", "köln", "wien",
            "münchen", "bayern", "minecraft", "java", "bedrock");

    /** Said to one player after the other, without umlauts and with every letter once: {@link Similarity#courtesy}. */
    private static final Set<String> COURTESIES = Stream.of(
            "welcome", "wb", "welcomeback", "hello", "hi", "hey", "hiya", "heyo", "yo", "morning", "goodmorning", "goodnight", "gn", "gm", "bye", "byebye",
            "cya", "thanks", "thank", "thankyou", "thx", "ty", "tysm", "np", "sorry", "sry", "congrats", "congratulations", "grats", "gz", "gg",
            "ggs", "ggwp", "wp", "gl", "glhf", "hf",
            "willkommen", "willkommenzurück", "hallo", "halli", "hallöchen", "hej", "moin", "moinmoin", "servus", "grüßdich", "grüezi", "tag", "gutenmorgen",
            "gutenabend", "gutennacht", "gutenacht", "morgen", "nabend", "tschüss", "tschüssi", "tschau", "ciao", "bisdann", "bisspäter", "danke",
            "dankeschön", "dankedir", "bitte", "bitteschön", "gerne", "glückwunsch", "gratuliere", "gratulation",
            "bienvenue", "bienvenido", "bienvenidos", "bienvenida", "benvenuto", "benvenuti", "bonjour", "bonsoir", "salut", "merci", "hola", "buenas",
            "gracias", "adios", "grazie", "buongiorno", "obrigado", "obrigada", "bemvindo", "welkom", "hoi", "bedankt", "dankje", "witaj", "witam", "siema",
            "cześć", "dzięki", "tak", "hoşgeldin", "teşekkürler", "sağol", "спасибо", "привет")
            .map(word -> WordPattern.squeezed(Similarity.essence(FoldedText.of(word))))
            .collect(Collectors.toUnmodifiableSet());

    /** Parts of the names servers have: "coolcraft", "mysmp", "funmc". */
    private static final Set<String> SERVER_PARTS = Set.of("craft", "smp", "pvp", "server", "network");
    private static final Set<String> NO_SERVERS = Set.of("minecraft", "aircraft", "witchcraft", "handcraft", "warcraft", "starcraft", "gameserver",
            "testserver", "discordserver", "webserver", "rootserver", "homeserver");

    private ChatWords() {
    }

    static boolean ordinary(String word) {
        return ORDINARY.contains(word);
    }

    static boolean courtesy(String squeezed) {
        return COURTESIES.contains(squeezed);
    }

    /** Whether {@code name} says itself that it is a server. */
    static boolean namesAServer(String name) {
        if (ordinary(name) || NO_SERVERS.contains(name) || SERVER_PARTS.contains(name)) {
            return false;
        }
        return name.length() >= 5 && (name.startsWith("mc") || name.endsWith("mc")) || SERVER_PARTS.stream().anyMatch(name::contains);
    }
}
