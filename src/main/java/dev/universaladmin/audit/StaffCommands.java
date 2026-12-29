package dev.universaladmin.audit;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/**
 * Which commands of the game and of other plugins belong in the audit log:
 * those that hand out power or things, or stop the server. What UniversalAdmin
 * does itself is recorded as an action, also when it was typed.
 *
 * <p>A fixed list on purpose. {@code /setblock}, {@code /fill} and the like
 * would bury everything else as soon as somebody builds with them.
 */
final class StaffCommands {

    private static final Set<String> RECORDED = Set.of(
            "op", "deop",
            "lp", "luckperms", "perm", "perms", "permission", "permissions",
            "give", "item", "enchant", "loot", "effect", "attribute", "clear", "xp", "experience",
            "gamemode", "defaultgamemode", "kill",
            "stop", "restart", "reload", "rl");

    /** Commands UniversalAdmin has, too: only the game's own ones, which it does not see, are recorded here. */
    private static final Set<String> RECORDED_FROM_THE_GAME = Set.of(
            "ban", "ban-ip", "pardon", "pardon-ip", "kick", "whitelist");

    /** What follows may be a password. Checked before anything else, so no list can ever bring one into the log. */
    private static final Set<String> NEVER = Set.of(
            "login", "l", "log", "register", "reg", "unregister", "unreg", "logout",
            "changepassword", "changepass", "changepw", "cp", "resetpassword", "setpassword", "password", "passwd", "pw", "pass",
            "authme", "auth", "2fa", "totp", "pin", "premium", "cracked", "email", "recover", "captcha");

    /** What runs another command, after the word {@code run}. */
    private static final Set<String> RUN_OTHERS = Set.of("execute", "return");

    private static final int LONGEST = 200;

    private StaffCommands() {
    }

    /**
     * @param text   what to write down: the whole command, at most {@value #LONGEST} characters of it
     * @param name   the recorded command, in {@code /execute ... run give ...} that is {@code give}
     * @param player a name that may be the player it was done to; {@code null} if there is none
     */
    record Match(String text, String name, String player) {
    }

    /** @param typed with or without the slash */
    static Optional<Match> match(String typed) {
        String command = typed.strip();
        command = command.startsWith("/") ? command.substring(1).strip() : command;
        if (command.isEmpty()) {
            return Optional.empty();
        }
        List<String> words = List.of(command.split("\\s+"));
        boolean runsOthers = RUN_OTHERS.contains(name(words.getFirst()));
        Match found = null;
        for (int i = 0; i < words.size(); i++) {
            if (i > 0 && !(runsOthers && words.get(i - 1).equalsIgnoreCase("run"))) {
                continue;
            }
            String name = name(words.get(i));
            if (NEVER.contains(name)) {
                return Optional.empty();
            }
            if (found == null && (RECORDED.contains(name) || RECORDED_FROM_THE_GAME.contains(name) && isGames(words.get(i)))) {
                List<String> rest = words.subList(i, words.size());
                String whole = String.join(" ", words);
                found = new Match(cut(whole.length() <= LONGEST ? whole : String.join(" ", rest)), name, player(name, rest));
            }
        }
        return Optional.ofNullable(found);
    }

    /** Without the plugin in front: {@code minecraft:op} is {@code op}. */
    private static String name(String label) {
        String plain = label.startsWith("/") ? label.substring(1) : label;
        return plain.substring(plain.lastIndexOf(':') + 1).toLowerCase(Locale.ROOT);
    }

    private static boolean isGames(String label) {
        return label.toLowerCase(Locale.ROOT).startsWith("minecraft:");
    }

    /** Where the command has the player's name - no guessing: somebody may well be called "diamond". */
    private static String player(String name, List<String> words) {
        int place = switch (name) {
            case "op", "deop", "give", "enchant", "attribute", "clear", "kill", "ban", "pardon", "kick" -> 1;
            case "gamemode", "effect", "loot", "xp", "experience" -> 2;
            case "whitelist" -> 2;
            case "lp", "luckperms", "perm", "perms", "permission", "permissions" -> words.size() > 1 && words.get(1).equalsIgnoreCase("user") ? 2 : -1;
            case "item" -> words.size() > 2 && words.get(2).equalsIgnoreCase("entity") ? 3 : 1;
            default -> -1;
        };
        return place > 0 && place < words.size() && words.get(place).matches("\\w{1,16}") ? words.get(place) : null;
    }

    private static String cut(String text) {
        return text.length() <= LONGEST ? text : text.substring(0, LONGEST - 3) + "...";
    }
}
