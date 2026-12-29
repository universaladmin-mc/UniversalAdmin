package dev.universaladmin.modules.chat.protection;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.function.Function;

/**
 * The commands whose text other players read, as the owner lists them:
 * {@code msg <player> <text>}, {@code me <text>}, {@code mail send <player>
 * <text>}. Finds the text in a typed command line.
 */
public final class CheckedCommands {

    static final List<String> DEFAULTS = List.of(
            "msg <player> <text>", "tell <player> <text>", "w <player> <text>", "whisper <player> <text>", "m <player> <text>",
            "pm <player> <text>", "dm <player> <text>", "message <player> <text>", "mail send <player> <text>",
            "me <text>", "r <text>", "reply <text>", "teammsg <text>", "tm <text>");

    private static final String TEXT = "<text>";

    /**
     * Where the text of a command line begins.
     *
     * @param recipient what stands for {@code <player>} and the like, in lower case; empty if the command has none
     */
    record Match(String prefix, String text, String recipient) {
    }

    private record Command(String label, List<String> arguments) {
    }

    private final List<Command> commands = new ArrayList<>();

    CheckedCommands(List<String> lines) {
        for (String line : lines) {
            List<String> words = words(line);
            if (problem(line, words) == null) {
                commands.add(new Command(words.getFirst(), words.subList(1, words.size() - 1)));
            }
        }
    }

    /** What is wrong with the first line that cannot be used, for the settings. */
    static Optional<String> problem(List<String> lines) {
        return lines.stream().map(line -> problem(line, words(line))).filter(problem -> problem != null).findFirst();
    }

    private static String problem(String line, List<String> words) {
        return words.size() >= 2 && words.getLast().equals(TEXT) && !words.getFirst().startsWith("<") ? null
                : "must be written like 'msg <player> <text>' or 'me <text>' (was '" + line + "')";
    }

    private static List<String> words(String line) {
        String trimmed = line.trim().toLowerCase(Locale.ROOT);
        return List.of((trimmed.startsWith("/") ? trimmed.substring(1) : trimmed).split("\\s+"));
    }

    /**
     * @param line  as typed, with its slash
     * @param names every other name of the command with this label - its own
     *     name and its aliases, so that one listed name covers all of them
     */
    Optional<Match> find(String line, Function<String, List<String>> names) {
        int labelEnd = wordEnd(line, 0);
        String label = line.substring(line.startsWith("/") ? 1 : 0, labelEnd).toLowerCase(Locale.ROOT);
        if (label.isEmpty() || labelEnd == line.length()) {
            return Optional.empty();
        }
        String bare = label.substring(label.indexOf(':') + 1);
        for (Command command : commands) {
            if (command.label().equals(bare)) {
                Optional<Match> match = textOf(line, labelEnd, command);
                if (match.isPresent()) {
                    return match;
                }
            }
        }
        List<String> others = names.apply(label);
        for (Command command : commands) {
            if (others.contains(command.label())) {
                Optional<Match> match = textOf(line, labelEnd, command);
                if (match.isPresent()) {
                    return match;
                }
            }
        }
        return Optional.empty();
    }

    private static Optional<Match> textOf(String line, int labelEnd, Command command) {
        int position = labelEnd;
        List<String> recipient = new ArrayList<>();
        for (String argument : command.arguments()) {
            int start = wordStart(line, position);
            int end = wordEnd(line, start);
            String typed = line.substring(start, end).toLowerCase(Locale.ROOT);
            if (typed.isEmpty() || !argument.startsWith("<") && !argument.equals(typed)) {
                return Optional.empty();
            }
            if (argument.startsWith("<")) {
                recipient.add(typed);
            }
            position = end;
        }
        int start = wordStart(line, position);
        return start == line.length() ? Optional.empty() : Optional.of(
                new Match(line.substring(0, start), line.substring(start), String.join(" ", recipient)));
    }

    private static int wordStart(String line, int from) {
        int i = from;
        while (i < line.length() && line.charAt(i) == ' ') {
            i++;
        }
        return i;
    }

    private static int wordEnd(String line, int from) {
        int end = line.indexOf(' ', from);
        return end < 0 ? line.length() : end;
    }

    /** {@code names} in lower case, without {@code plugin:}. */
    static List<String> bare(String... names) {
        return Arrays.stream(names).map(name -> name.toLowerCase(Locale.ROOT)).map(name -> name.substring(name.indexOf(':') + 1)).toList();
    }
}
