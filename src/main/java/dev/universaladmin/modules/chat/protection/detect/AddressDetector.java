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
 * ending ({@link Endings}), on what is before the dot ({@link ChatWords}) and
 * on how the dot was written: {@code example.com} is one by itself, {@code
 * example.gg} needs something else that says so - a path, a port, a prefix
 * such as {@code play.}, or "join" or "ip" right before it. Decimal numbers,
 * versions, file names and Java packages are not addresses. In doubt it is
 * none: an advert that slips through costs less than a player who may not
 * say an ordinary sentence.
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
    private static final Set<String> VERSION_WORDS = Set.of("version", "versions", "v", "ver", "vers", "paper", "spigot", "purpur", "folia",
            "java", "jdk", "jre", "build", "update", "release", "patch", "forge", "neoforge", "fabric", "optifine", "sodium", "plugin", "mod");
    private static final int MAX_LABELS = 8;
    /** "ip von unserem neuen server ist example.fun" - more words have nothing to do with it any more. */
    private static final int MAX_BETWEEN = 4;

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

    /**
     * A run of letters, digits and hyphens.
     *
     * @param spelled typed with spaces between the letters
     * @param foreign typed without a single Latin letter; {@code text} are the ones it looks like
     */
    private record Label(int start, int end, String text, boolean spelled, boolean foreign) {

        boolean number() {
            for (int i = 0; i < text.length(); i++) {
                if (text.charAt(i) < '0' || text.charAt(i) > '9') {
                    return false;
                }
            }
            return true;
        }

        boolean latin() {
            return text.chars().allMatch(c -> c < 0x0250);
        }

        boolean umlauts() {
            return !FoldedText.withoutUmlauts(text).equals(text);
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
        /** The last label that is part of an address already. */
        private int reported = -1;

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
                raw.add(new Label(start, i, latin == null ? label : latin, false, latin != null && label.chars().allMatch(c -> c >= 0x0250)));
            }
            for (int i = 0; i < raw.size(); ) {
                int end = spelledUntil(raw, i);
                if (end - i >= 2) {
                    StringBuilder word = new StringBuilder();
                    raw.subList(i, end).forEach(letter -> word.append(letter.text()));
                    addLabel(new Label(raw.get(i).start(), raw.get(end - 1).end(), word.toString(), true, raw.get(i).foreign()));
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
            Label name = labels.get(end - 1);
            Label ending = labels.get(end);
            boolean typedAsLink = scheme(start) || end - start >= 2 && labels.get(start).text().equals("www");
            Endings.Kind kind = Endings.kindOf(ending.text());
            if (kind == null && !(typedAsLink && ending.text().length() >= 2 && !ending.number())) {
                return -1;
            }
            // "ее" and "сом" are Russian words - and endings only if a whole address is typed in look-alikes.
            if (ending.foreign() && (ending.text().length() <= 2 || !name.latin() || name.text().length() <= 3)) {
                return -1;
            }
            boolean freeHost = end - start >= 2 && dot != Dot.COMMA && Endings.isFreeHost(name.text(), ending.text());
            boolean proven = typedAsLink || freeHost || proven(kind, dot, start, end);
            // "java.net.SocketException", "example.com.jar": the ending is in the middle of something longer.
            boolean cutOff = end < last && dots.get(end) == Dot.PLAIN;
            if (cutOff && !proven || !proven && !convincing(kind, dot, start, end)) {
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

        /** Whether a port, a path or the first part says that this is an address, whatever the sentence around it. */
        private boolean proven(Endings.Kind kind, Dot dot, int start, int end) {
            String name = labels.get(end - 1).text();
            boolean word = kind != Endings.Kind.CLEAR && kind != Endings.Kind.COUNTRY;
            // "a. com:25565" and "a,com/shop" still are; "yes. no/maybe" and "1.team/2.team" are not.
            if ((dot == Dot.SENTENCE || dot == Dot.COMMA) && word || labels.get(end - 1).number() && name.length() < 3) {
                return false;
            }
            String first = labels.get(start).text();
            if (end - start >= 2 && (first.equals("play") || first.equals("mc"))) {
                return true;
            }
            if (ChatWords.ordinary(name)) {
                // "nice.gg/wp", "base.at:1200" - but "play.shop.com" is one.
                return end - start >= 2 && !word && SERVER_PREFIXES.contains(first);
            }
            return portAfter(end) || pathAfter(end) && !(onlyCodesAfter(end) && (dot == Dot.SENTENCE || dot == Dot.COMMA))
                    || end - start >= 2 && SERVER_PREFIXES.contains(first);
        }

        private boolean convincing(Endings.Kind kind, Dot dot, int start, int end) {
            Label name = labels.get(end - 1);
            Label ending = labels.get(end);
            String word = name.text();
            if (name.number() || word.startsWith("-") || word.endsWith("-") || dot != Dot.DISGUISED && ChatWords.ordinary(word)
                    || kind != Endings.Kind.CLEAR && kind != Endings.Kind.COUNTRY && (ChatWords.ANNOUNCING.contains(word) || name.umlauts())) {
                return false;
            }
            boolean spelledOut = name.spelled() && word.length() >= 3 && ending.spelled();
            if (dot == Dot.DISGUISED || spelledOut && dot != Dot.SENTENCE) {
                return true;
            }
            boolean certain = Endings.isUnmistakable(ending.text());
            return switch (dot) {
                case PLAIN -> !ChatWords.FILES.contains(word + "." + ending.text()) && switch (kind) {
                    case CLEAR -> (word.length() >= 2 || ending.text().equals("com")) && !endingIsAWord(end);
                    case COUNTRY -> word.length() >= 2 && (end - start >= 2 || pointedAt(start, end));
                    case SHORT_WORD -> word.length() >= 3 && (end - start >= 2 && endsThere(end) || pointedAt(start, end));
                    case WORDLIKE -> announced(start) && !goesOn(end);
                    case COMMON_WORD -> announced(start) && endsThere(end);
                };
                case SPACED, WORD -> word.length() >= 3 && (dot == Dot.SPACED || !ARTICLES.contains(word)) && switch (kind) {
                    case CLEAR, COUNTRY -> certain || announced(start) || announcedAfter(end) || endsThere(end) && !ending.text().equals("net");
                    case SHORT_WORD, WORDLIKE -> (announced(start) || announcedAfter(end)) && !goesOn(end);
                    case COMMON_WORD -> dot == Dot.SPACED && announced(start) && endsThere(end);
                };
                case SENTENCE -> word.length() >= 3 && certain && endsThere(end);
                case COMMA -> word.length() >= 3 && (kind == Endings.Kind.CLEAR || kind == Endings.Kind.COUNTRY) && endsThere(end)
                        && announced(start);
                case DISGUISED -> true;
            };
        }

        /** "gracias.de nada", "merci.de rien", "gefällt mir.net schlecht". */
        private boolean endingIsAWord(int end) {
            if (end + 1 >= labels.size() || ChatWords.namesAServer(labels.get(end - 1).text())) {
                return false;
            }
            String next = labels.get(end + 1).text();
            return switch (labels.get(end).text()) {
                case "de" -> ChatWords.AFTER_DE.contains(next);
                case "net" -> ChatWords.AFTER_NET.contains(next);
                default -> false;
            };
        }

        /** Whether a name with an ending that may as well be a word is meant as an address: by itself, by what it is called, or by the words next to it. */
        private boolean pointedAt(int start, int end) {
            return alone(start, end) || ChatWords.namesAServer(labels.get(end - 1).text())
                    || start > 0 && sameSentence(start - 1) && ChatWords.SERVERS.contains(labels.get(start - 1).text())
                    || (announced(start) || announcedAfter(end)) && !goesOn(end);
        }

        /** Whether the message is nothing but labels {@code start} to {@code end}. */
        private boolean alone(int start, int end) {
            return start == 0 && end == labels.size() - 1;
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
            boolean link = portAfter(end) || scheme(start) || dot == Dot.DISGUISED;
            // Minecraft for phones and consoles: 1.21.60.10, 26.10.132.3. Nobody has a server at one of these.
            boolean bedrock = octets[0] == 1 || octets[0] == 26;
            boolean looksLikeVersion = octets[0] < 32 && octets[1] < 32 && octets[2] < 32 && octets[3] < 32
                    || start > 0 && VERSION_WORDS.contains(labels.get(start - 1).text());
            // "koords 100.64.200.70", "kaufe 100.200.50.25 stück": numbers alone say nothing.
            boolean meant = announced(start) || !looksLikeVersion && dot != Dot.COMMA && (alone(start, end) || besideAServer(start, end));
            if (!link && (bedrock || !meant)) {
                return -1;
            }
            report(start, end, octets[0] + "." + octets[1] + "." + octets[2] + "." + octets[3]);
            return start;
        }

        /** Whether one of the {@link #MAX_BETWEEN} words before or the two behind has to do with a server. */
        private boolean besideAServer(int start, int end) {
            for (int i = Math.max(0, start - MAX_BETWEEN); i <= Math.min(labels.size() - 1, end + 2); i++) {
                String word = labels.get(i).text();
                if ((i < start || i > end) && (ChatWords.SERVERS.contains(word) || ChatWords.AROUND_NUMBERS.contains(word)
                        || ChatWords.ANNOUNCING.contains(word))) {
                    return true;
                }
            }
            return false;
        }

        /** This network and private ones are of no use to anybody else. */
        private static boolean isPublic(int[] ip) {
            return !(ip[0] == 0 || ip[0] == 10 || ip[0] == 127 || ip[0] >= 224 || ip[0] == 192 && ip[1] == 168
                    || ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31 || ip[0] == 169 && ip[1] == 254);
        }

        /** {@code discord gg/abc}, {@code .gg/abc} and {@code discord . gg / abc}: an invite with too little or too much in it. */
        private void invite(int first, int last) {
            for (int i = first; i <= last; i++) {
                Label label = labels.get(i);
                if (i <= reported || !label.text().equals("gg")) {
                    continue;
                }
                int code = labelAfterSlash(i);
                if (code < 0 || labels.get(code).text().length() < 2 || ChatWords.AFTER_GG.contains(labels.get(code).text())) {
                    continue;
                }
                boolean dotOnly = pathAfter(i) && label.start() > 0 && text.charAt(label.start() - 1) == '.'
                        && (label.start() == 1 || text.charAt(label.start() - 2) == ' ');
                boolean named = i > 0 && label.start() - labels.get(i - 1).end() <= 3 && !text.startsWith(", ", labels.get(i - 1).end())
                        && (labels.get(i - 1).text().equals("discord") || labels.get(i - 1).text().equals("dc"));
                if (named) {
                    report(i - 1, i, code, "discord.gg");
                } else if (dotOnly) {
                    report(i, i, code, "discord.gg");
                }
            }
        }

        /** The label after {@code /} or {@code " / "} behind label {@code label}, or -1. */
        private int labelAfterSlash(int label) {
            if (label + 1 >= labels.size()) {
                return -1;
            }
            int from = labels.get(label).end();
            int to = labels.get(label + 1).start();
            return to - from <= 3 && text.substring(from, to).strip().equals("/") ? label + 1 : -1;
        }

        // --- what surrounds an address ---

        private boolean scheme(int label) {
            return label > 0 && SCHEMES.contains(labels.get(label - 1).text())
                    && text.startsWith("://", labels.get(label - 1).end()) && labels.get(label).start() == labels.get(label - 1).end() + 3;
        }

        private boolean portAfter(int label) {
            return portEnd(labels.get(label).end()) > 0;
        }

        /** The end of {@code :25565} at {@code from}, or -1. */
        private int portEnd(int from) {
            int i = from;
            if (i >= text.length() || text.charAt(i) != ':') {
                return -1;
            }
            i++;
            boolean apart = i < text.length() && text.charAt(i) == ' ';
            if (apart) {
                i++;
            }
            int digits = i;
            while (i < text.length() && text.charAt(i) >= '0' && text.charAt(i) <= '9') {
                i++;
            }
            boolean whole = i == text.length() || !Character.isLetter(text.charAt(i));
            // Two digits are a time or a score: "es ist um:20", and three numbers in a row are a place: "base.at:1200 64 300".
            if (!whole || i - digits < 3 || i - digits > 5 || i + 1 < text.length() && text.charAt(i) == ' ' && Character.isDigit(text.charAt(i + 1))) {
                return -1;
            }
            // "kasse.in: 5000 coins" is a price; with a space, only the ports of Minecraft are one.
            String number = text.substring(digits, i);
            return !apart || number.startsWith("255") && number.length() == 5 || number.startsWith("1913") && number.length() == 5 ? i : -1;
        }

        /** Whether the path is something like {@code /en} or {@code /de/at}. */
        private boolean onlyCodesAfter(int label) {
            for (int code = labelAfterSlash(label); code >= 0; code = labelAfterSlash(code)) {
                if (!ChatWords.CODES.contains(labels.get(code).text())) {
                    return false;
                }
            }
            return true;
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

        /** Whether the sentence goes on as if the ending were its first word: "spawn.shop ist offen". */
        private boolean goesOn(int end) {
            return !endsThere(end) && end + 1 < labels.size() && ChatWords.GOING_ON.contains(labels.get(end + 1).text());
        }

        /** Whether the words right before label {@code start} announce an address: "join", "ip:", "kommt auf unseren server". */
        private boolean announced(int start) {
            int i = start - 1;
            if (i >= 0 && ChatWords.OF_THINGS.contains(labels.get(i).text())) {
                return false;
            }
            for (int between = 0; i >= 0 && sameSentence(i); i--) {
                String word = labels.get(i).text();
                if (ChatWords.ANNOUNCING.contains(word)) {
                    return true;
                }
                if (ChatWords.PREPOSITIONS.contains(word) && verbBefore(i)) {
                    return true;
                }
                if (++between > MAX_BETWEEN || !ChatWords.BETWEEN.contains(word)) {
                    return false;
                }
            }
            return false;
        }

        /** "kommt auf", also "kommt alle auf". */
        private boolean verbBefore(int preposition) {
            int i = preposition - 1;
            if (i > 0 && sameSentence(i) && ChatWords.BETWEEN.contains(labels.get(i).text())) {
                i--;
            }
            return i >= 0 && sameSentence(i) && ChatWords.VERBS.contains(labels.get(i).text());
        }

        /** "example dot net join". */
        private boolean announcedAfter(int end) {
            return end + 1 < labels.size() && sameSentence(end) && ChatWords.ANNOUNCING.contains(labels.get(end + 1).text());
        }

        /** Whether nothing separates label {@code label} from the next one. */
        private boolean sameSentence(int label) {
            for (int i = labels.get(label).end(); i < labels.get(label + 1).start(); i++) {
                if (".,;!?".indexOf(text.charAt(i)) >= 0) {
                    return false;
                }
            }
            return true;
        }

        /** An invite whose code is label {@code code}. */
        private void report(int start, int end, int code, String host) {
            String path = "/" + labels.get(code).text();
            add(start, labels.get(code).end(), code, host, path, host + path);
        }

        private void report(int start, int end, String host) {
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
                // The sentence goes on after it: "discord.gg/example, come along".
                while (".,;:!?)\"'".indexOf(text.charAt(to - 1)) >= 0) {
                    to--;
                }
            }
            String path = text.substring(pathStart, to);
            add(start, to, end, host, path, host + (port > 0 ? text.substring(hostEnd, port).replace(" ", "") : "") + path);
        }

        /** @param last the last label of it */
        private void add(int start, int to, int last, String host, String path, String shown) {
            reported = Math.max(reported, last);
            if (!allowed.covers(host, path)) {
                int from = scheme(start) ? labels.get(start - 1).start() : labels.get(start).start();
                found.add(new Address(message.original(from, to), shown.length() > 60 ? shown.substring(0, 60) + "..." : shown));
            }
        }
    }

    private static boolean isLabelCharacter(char c) {
        return Character.isLetterOrDigit(c) || c == '-' || c == '_';
    }
}
