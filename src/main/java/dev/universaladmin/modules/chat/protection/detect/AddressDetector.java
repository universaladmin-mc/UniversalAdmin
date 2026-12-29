package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Finds web addresses, invite links and IP addresses, also written as
 * {@code example . com}, {@code example(dot)com} or {@code e x a m p l e . c o m}.
 *
 * <p>The hard part is the text that only looks like one. People forget the
 * space after a full stop ("ok.dann", "gut.at home"), and half of the short
 * endings are words. So how much proof an address needs depends on its
 * ending ({@link Endings}) and on how the dot was written: {@code example.com}
 * is one by itself, {@code example.gg} needs something else that says so - a
 * path, a port, a prefix such as {@code play.}, or words such as "join" or
 * "ip" - and {@code example.me} needs even more. Decimal numbers, versions,
 * file names and Java packages are not addresses.
 *
 * <p>A hand-written scan without regular expressions: its time grows with the
 * length of the text and nothing else. Immutable, safe on any thread.
 */
public final class AddressDetector {

    /** An address: where it is, and its readable form ({@code example.com:25565}). */
    public record Address(Span span, String text) {
    }

    private static final Set<String> SCHEMES = Set.of("http", "https", "hxxp", "hxxps");
    private static final Set<String> SERVER_PREFIXES = Set.of("play", "mc", "join", "hub", "lobby", "pvp", "smp", "server",
            "survival", "minecraft", "bedrock", "pe", "map", "dynmap", "shop", "store", "vote", "web", "forum", "discord", "ts", "ts3");
    private static final Set<String> DOT_WORDS = Set.of("dot", "punkt");
    /** Before one of the {@link #DOT_WORDS} they make it an ordinary word: "the dot", "einen Punkt". */
    private static final Set<String> ARTICLES = Set.of("the", "this", "that", "every", "each", "one", "der", "den", "dem", "des", "ein",
            "einen", "einem", "dieser", "diesen", "jeder", "jeden", "kein", "keinen", "mein", "meinen", "zum", "vom", "red");
    private static final Set<String> CONTEXT = Set.of("join", "joint", "visit", "besuch", "besucht", "connect", "ip", "ips",
            "adresse", "address", "addy", "website", "webseite", "homepage", "discord", "dc", "invite", "einladung", "link", "url");
    private static final Set<String> CONTEXT_VERBS = Set.of("komm", "kommt", "komme", "geh", "geht", "gehe", "spiel", "spielt",
            "schau", "schaut", "go", "play", "check");
    private static final Set<String> CONTEXT_PREPOSITIONS = Set.of("auf", "on", "to", "out");
    /** What people say right before "gg", "fun" or "live" without meaning an address. */
    private static final Set<String> CHAT_WORDS = Set.of("game", "games", "team", "wp", "nice", "ok", "okay", "one", "fight", "match",
            "ez", "guys", "all", "lol", "server", "rip", "win", "round", "runde", "spiel", "alles", "gut", "ja", "yes", "well", "played");
    private static final Set<String> VERSION_WORDS = Set.of("version", "versions", "v", "ver", "vers", "paper", "spigot", "purpur", "folia",
            "java", "jdk", "jre", "build", "update", "release", "patch", "forge", "neoforge", "fabric", "optifine", "sodium", "plugin", "mod");
    /** Packages and frameworks that end like an address. */
    private static final Set<String> NOT_ADDRESSES = Set.of("asp.net", "vb.net", "ado.net", "java.net", "java.io");

    private static final int MAX_LABELS = 8;

    /** How the dot between two parts was written, from certain to vague. */
    private enum Dot {
        /** {@code a.b} */
        PLAIN,
        /** {@code a(dot)b}, {@code a[.]b} */
        DISGUISED,
        /** {@code a . b}, {@code a .b} */
        SPACED,
        /** {@code a dot b} */
        WORD,
        /** {@code a. b} - usually the end of a sentence. */
        SENTENCE,
        /** {@code a,b} */
        COMMA
    }

    /** A run of letters, digits and hyphens. {@code spelled}: typed with spaces between the letters. */
    private record Label(int start, int end, String text, boolean spelled) {

        boolean number() {
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                    return false;
                }
            }
            return true;
        }
    }

    private final AllowedAddresses allowed;

    public AddressDetector(AllowedAddresses allowed) {
        this.allowed = allowed;
    }

    /** Every address in {@code message} that is not on the allow list. */
    public List<Address> find(FoldedText message) {
        String text = message.text();
        if (!mayContainAddress(text)) {
            return List.of();
        }
        return new Scan(message).run();
    }

    /** Most messages have no dot in any form; they are done here. */
    private static boolean mayContainAddress(String text) {
        return text.indexOf('.') >= 0 || text.indexOf(',') >= 0 || text.contains("dot") || text.contains("punkt")
                || text.contains("gg/") || text.contains("gg /");
    }

    private final class Scan {

        private final FoldedText message;
        private final String text;
        private final List<Label> labels = new ArrayList<>();
        /** The dot after each label, or {@code null}. */
        private final List<Dot> dots = new ArrayList<>();
        private final List<Address> found = new ArrayList<>();
        /** Positions of labels that announce an address ("join", "ip"); computed when first needed. */
        private List<Integer> announcements;

        Scan(FoldedText message) {
            this.message = message;
            this.text = message.text();
            readLabels();
        }

        List<Address> run() {
            for (int first = 0; first < labels.size(); ) {
                int last = first;
                while (last < labels.size() - 1 && dots.get(last) != null) {
                    last++;
                }
                if (last > first) {
                    chain(first, last);
                }
                invite(first, last);
                first = last + 1;
            }
            return List.copyOf(found);
        }

        // --- reading ---

        private void readLabels() {
            List<Label> raw = new ArrayList<>();
            for (int i = 0; i < text.length(); ) {
                if (!isLabelCharacter(text.charAt(i))) {
                    i++;
                    continue;
                }
                int start = i;
                while (i < text.length() && isLabelCharacter(text.charAt(i))) {
                    i++;
                }
                String label = text.substring(start, i);
                String latin = FoldedText.withoutLookalikes(label);
                raw.add(new Label(start, i, latin == null ? label : latin, false));
            }
            for (int i = 0; i < raw.size(); ) {
                int end = spelledUntil(raw, i);
                if (end - i >= 2) {
                    StringBuilder word = new StringBuilder();
                    raw.subList(i, end).forEach(letter -> word.append(letter.text()));
                    addLabel(new Label(raw.get(i).start(), raw.get(end - 1).end(), word.toString(), true));
                    i = end;
                } else if (isDotWord(raw, i)) {
                    dots.set(dots.size() - 1, bracketed(raw, i) ? Dot.DISGUISED : Dot.WORD);
                    i++;
                } else {
                    addLabel(raw.get(i++));
                }
            }
        }

        /** The end of the letters typed one by one from {@code from} on ("c o m"). */
        private int spelledUntil(List<Label> raw, int from) {
            int end = from;
            while (end < raw.size() && raw.get(end).text().length() == 1
                    && (end == from || raw.get(end).start() - raw.get(end - 1).end() == 1 && text.charAt(raw.get(end).start() - 1) == ' ')) {
                end++;
            }
            return end;
        }

        private void addLabel(Label label) {
            if (!labels.isEmpty() && dots.getLast() == null) {
                dots.set(dots.size() - 1, dotBetween(labels.getLast().end(), label.start()));
            }
            labels.add(label);
            dots.add(null);
        }

        /** "dot" or "punkt" between two words, not at the start or end. */
        private boolean isDotWord(List<Label> raw, int index) {
            if (index == 0 || index + 1 >= raw.size() || labels.isEmpty() || dots.getLast() != null
                    || !DOT_WORDS.contains(raw.get(index).text())) {
                return false;
            }
            return bracketed(raw, index)
                    || blank(raw.get(index - 1).end(), raw.get(index).start()) && blank(raw.get(index).end(), raw.get(index + 1).start());
        }

        private boolean bracketed(List<Label> raw, int index) {
            String before = text.substring(raw.get(index - 1).end(), raw.get(index).start()).strip();
            String after = text.substring(raw.get(index).end(), raw.get(index + 1).start()).strip();
            return before.length() == 1 && after.length() == 1 && "([{<*_-".indexOf(before.charAt(0)) >= 0 && ")]}>*_-".indexOf(after.charAt(0)) >= 0;
        }

        private boolean blank(int from, int to) {
            return to > from && to - from <= 3 && text.substring(from, to).isBlank();
        }

        private Dot dotBetween(int from, int to) {
            if (to - from > 7) {
                return null;
            }
            String gap = text.substring(from, to);
            if (gap.equals(".")) {
                return Dot.PLAIN;
            }
            if (gap.equals(",")) {
                return Dot.COMMA;
            }
            String core = gap.strip();
            if (core.equals(".")) {
                return gap.charAt(0) == '.' ? Dot.SENTENCE : Dot.SPACED;
            }
            if (core.length() >= 3 && "([{<".indexOf(core.charAt(0)) >= 0 && ")]}>".indexOf(core.charAt(core.length() - 1)) >= 0
                    && core.substring(1, core.length() - 1).strip().equals(".")) {
                return Dot.DISGUISED;
            }
            return null;
        }

        // --- deciding ---

        /** Looks for addresses in labels {@code first} to {@code last}, which are all joined by some kind of dot. */
        private void chain(int first, int last) {
            for (int end = last; end > first; ) {
                int start = ipStart(first, end);
                if (start < 0) {
                    start = hostStart(first, last, end);
                }
                end = start < 0 ? end - 1 : start - 1;
            }
        }

        /** The first label of the host that ends with label {@code end}, after reporting it; -1 if there is none. */
        private int hostStart(int first, int last, int end) {
            Dot dot = dots.get(end - 1);
            int start = end - 1;
            while (start > first && end - start < MAX_LABELS && belongsTo(dots.get(start - 1), dot)) {
                start--;
            }
            String ending = labels.get(end).text();
            boolean typedAsLink = scheme(start) || end - start >= 2 && labels.get(start).text().equals("www");
            Endings.Kind kind = Endings.kindOf(ending);
            if (kind == null && !(typedAsLink && ending.length() >= 2 && !labels.get(end).number())) {
                return -1;
            }
            // "java.net.SocketException", "example.com.jar": the ending is in the middle of something longer.
            boolean cutOff = end < last && dots.get(end) == Dot.PLAIN;
            boolean proven = typedAsLink || portAfter(end) || pathAfter(end)
                    || end - start >= 2 && SERVER_PREFIXES.contains(labels.get(start).text());
            if (cutOff && !proven || !convincing(kind, dot, start, end, proven)) {
                return -1;
            }
            StringBuilder host = new StringBuilder();
            for (int i = start; i <= end; i++) {
                host.append(i == start ? "" : ".").append(labels.get(i).text());
            }
            report(start, end, host.toString());
            return start;
        }

        private static boolean belongsTo(Dot before, Dot dot) {
            return before == Dot.PLAIN || before == Dot.DISGUISED || before == dot && dot != Dot.SENTENCE;
        }

        private boolean convincing(Endings.Kind kind, Dot dot, int start, int end, boolean proven) {
            Label name = labels.get(end - 1);
            Label ending = labels.get(end);
            if (proven) {
                // "a. com:25565" and "a,com/shop" still are; "yes. no/maybe" is not.
                return dot != Dot.SENTENCE && dot != Dot.COMMA || kind == Endings.Kind.CLEAR;
            }
            if (name.number() || name.text().startsWith("-") || name.text().endsWith("-")) {
                return false;
            }
            boolean spelledOut = name.spelled() && name.text().length() >= 3 && ending.spelled();
            if (dot == Dot.DISGUISED || spelledOut && dot != Dot.SENTENCE) {
                return true;
            }
            int length = name.text().length();
            boolean com = Endings.isUnmistakable(ending.text());
            return switch (dot) {
                case PLAIN -> switch (kind) {
                    case CLEAR -> (length >= 2 || ending.text().equals("com")) && !NOT_ADDRESSES.contains(name.text() + "." + ending.text());
                    case WORDLIKE -> !CHAT_WORDS.contains(name.text()) && announced(start, end);
                    case COMMON_WORD -> endsThere(end) && announced(start, end);
                };
                case SPACED -> length >= 3 && switch (kind) {
                    case CLEAR -> com || announced(start, end) || endsThere(end) && !ending.text().equals("net");
                    case WORDLIKE -> !CHAT_WORDS.contains(name.text()) && announced(start, end);
                    case COMMON_WORD -> endsThere(end) && announced(start, end);
                };
                case WORD -> length >= 3 && !ARTICLES.contains(name.text()) && switch (kind) {
                    case CLEAR -> com || announced(start, end) || endsThere(end) && !ending.text().equals("net");
                    case WORDLIKE -> announced(start, end);
                    case COMMON_WORD -> false;
                };
                case SENTENCE -> length >= 3 && com && endsThere(end);
                case COMMA -> length >= 3 && kind == Endings.Kind.CLEAR && endsThere(end) && announced(start, end);
                case DISGUISED -> true;
            };
        }

        /** The first label of an IPv4 address that ends with label {@code end}, after reporting it; -1 if there is none. */
        private int ipStart(int first, int end) {
            int start = end - 3;
            if (start < first) {
                return -1;
            }
            Dot dot = dots.get(start);
            int[] octets = new int[4];
            for (int i = 0; i < 4; i++) {
                Label label = labels.get(start + i);
                boolean leadingZero = label.text().length() > 1 && label.text().charAt(0) == '0';
                if (label.text().length() > 3 || leadingZero || !label.number() || i < 3 && dots.get(start + i) != dot) {
                    return -1;
                }
                octets[i] = Integer.parseInt(label.text());
                if (octets[i] > 255) {
                    return -1;
                }
            }
            boolean longer = start > first && dots.get(start - 1) == Dot.PLAIN || dots.get(end) == Dot.PLAIN;
            if (longer || dot == Dot.SENTENCE || !isPublic(octets)) {
                return -1;
            }
            boolean proven = portAfter(end) || scheme(start) || announced(start, end);
            boolean looksLikeVersion = octets[0] < 32 && octets[1] < 32 && octets[2] < 32 && octets[3] < 32
                    || start > 0 && VERSION_WORDS.contains(labels.get(start - 1).text());
            if (!proven && (looksLikeVersion || dot == Dot.COMMA)) {
                return -1;
            }
            report(start, end, octets[0] + "." + octets[1] + "." + octets[2] + "." + octets[3]);
            return start;
        }

        /** This network and private ones are of no use to anybody else. */
        private static boolean isPublic(int[] ip) {
            return !(ip[0] == 0 || ip[0] == 10 || ip[0] == 127 || ip[0] >= 224 || ip[0] == 192 && ip[1] == 168
                    || ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31 || ip[0] == 169 && ip[1] == 254);
        }

        /** {@code discord gg/abc} and {@code .gg/abc}: an invite whose dot or name was left out. */
        private void invite(int first, int last) {
            for (int i = first; i <= last; i++) {
                Label label = labels.get(i);
                if (!label.text().equals("gg") || !pathAfter(i) || label.end() + 1 >= text.length()) {
                    continue;
                }
                boolean dotOnly = label.start() > 0 && text.charAt(label.start() - 1) == '.'
                        && (label.start() == 1 || text.charAt(label.start() - 2) == ' ');
                boolean named = i > 0 && dots.get(i - 1) == null && label.start() - labels.get(i - 1).end() <= 3
                        && (labels.get(i - 1).text().equals("discord") || labels.get(i - 1).text().equals("dc"));
                if (named) {
                    report(i - 1, i, "discord.gg");
                } else if (dotOnly) {
                    report(i, i, "discord.gg");
                }
            }
        }

        // --- what surrounds an address ---

        private boolean scheme(int label) {
            return label > 0 && SCHEMES.contains(labels.get(label - 1).text())
                    && text.startsWith("://", labels.get(label - 1).end()) && labels.get(label).start() == labels.get(label - 1).end() + 3;
        }

        private boolean portAfter(int label) {
            return portEnd(labels.get(label).end()) > 0;
        }

        /** The end of {@code :25565} (or {@code : 25565}) at {@code from}, or -1. */
        private int portEnd(int from) {
            int i = from;
            if (i >= text.length() || text.charAt(i) != ':') {
                return -1;
            }
            i++;
            if (i < text.length() && text.charAt(i) == ' ') {
                i++;
            }
            int digits = i;
            while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                i++;
            }
            boolean whole = i == text.length() || !Character.isLetter(text.charAt(i));
            // Two digits are a time or a score: "es ist um:20".
            return whole && i - digits >= 3 && i - digits <= 5 ? i : -1;
        }

        private boolean pathAfter(int label) {
            int slash = labels.get(label).end();
            return slash + 1 < text.length() && text.charAt(slash) == '/' && Character.isLetterOrDigit(text.charAt(slash + 1));
        }

        /** Whether nothing but punctuation follows label {@code label} in its sentence. */
        private boolean endsThere(int label) {
            int i = labels.get(label).end();
            while (i < text.length() && text.charAt(i) == ' ') {
                i++;
            }
            return i == text.length() || !Character.isLetterOrDigit(text.charAt(i));
        }

        /** Whether the rest of the message talks about an address. */
        private boolean announced(int start, int end) {
            if (announcements == null) {
                announcements = new ArrayList<>();
                for (int i = 0; i < labels.size(); i++) {
                    String word = labels.get(i).text();
                    if (CONTEXT.contains(word)
                            || CONTEXT_PREPOSITIONS.contains(word) && i > 0 && CONTEXT_VERBS.contains(labels.get(i - 1).text())) {
                        announcements.add(i);
                    }
                }
            }
            for (int position : announcements) {
                if (position < start || position > end) {
                    return true;
                }
            }
            return false;
        }

        private void report(int start, int end, String host) {
            int from = scheme(start) ? labels.get(start - 1).start() : labels.get(start).start();
            int to = labels.get(end).end();
            int port = portEnd(to);
            int hostEnd = to;
            if (port > 0) {
                to = port;
            }
            int pathStart = to;
            if (to < text.length() && text.charAt(to) == '/') {
                while (to < text.length() && text.charAt(to) != ' ') {
                    to++;
                }
            }
            String path = text.substring(pathStart, to);
            if (!allowed.covers(host, path)) {
                String shown = host + (port > 0 ? text.substring(hostEnd, port).replace(" ", "") : "") + path;
                found.add(new Address(message.original(from, to), shown.length() > 60 ? shown.substring(0, 60) + "..." : shown));
            }
        }
    }

    private static boolean isLabelCharacter(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_';
    }
}
