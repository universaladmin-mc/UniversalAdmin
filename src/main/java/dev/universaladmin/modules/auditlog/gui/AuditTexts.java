package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;

/**
 * An audit entry in the reader's language: a short title and a sentence from
 * {@code audit.entry.<namespace>.<action-name-with-dashes>.title}/{@code .text}.
 * The sentence gets the actor as {@code {0}}, the target as {@code {1}} and
 * the action's stored values ({@code arg.0}, ...) from {@code {2}} on. An
 * entry whose sentence needs a value it does not have - written before the
 * value was stored, or by an action without a sentence - shows who did it and
 * the English summary it was saved with, an action without a title its type.
 * The number of a punishment ({@link AuditDetails#NUMBER}) comes behind the
 * sentence. An entry about exactly one of them has a sentence of its own that
 * names it ({@code .text-number}): lifting one ban is not unbanning somebody
 * who has two.
 */
public final class AuditTexts {

    private static final Pattern PLACEHOLDER = Pattern.compile("\\{(\\d+)");
    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9_.\\-]+");
    /** Last parts of a text key that say nothing about what it names. */
    private static final Set<String> GENERIC = Set.of("name", "title", "label", "text");

    /** Longer lines of a value are broken. */
    private static final int LINE = 60;

    private AuditTexts() {
    }

    public static Component title(MessageService messages, AuditEvent event) {
        MessageKey key = MessageKey.of(base(event) + ".title");
        return messages.has(key) ? ComponentMessages.render(messages.get(key)) : Component.text(event.type().toString());
    }

    public static Component sentence(MessageService messages, AuditEvent event) {
        Component about = filled(messages, event, ".text-number");
        if (about != null) {
            return about;
        }
        Component sentence = withoutNumber(messages, event);
        Object number = event.metadata().get(AuditDetails.NUMBER);
        if (number == null) {
            return sentence;
        }
        String numbers = Stream.of(number.toString().split(",")).map(one -> "#" + one).collect(Collectors.joining(", "));
        return Component.textOfChildren(sentence, Component.space(), Component.text(numbers));
    }

    private static Component withoutNumber(MessageService messages, AuditEvent event) {
        Component sentence = filled(messages, event, ".text");
        return sentence != null ? sentence : Component.text(event.actor().displayName() + ": " + event.summary());
    }

    /** The sentence below {@code suffix} with the entry's values, {@code null} if there is none or it needs one the entry does not have. */
    private static Component filled(MessageService messages, AuditEvent event, String suffix) {
        MessageKey key = MessageKey.of(base(event) + suffix);
        if (!messages.has(key)) {
            return null;
        }
        List<Object> args = new ArrayList<>();
        args.add(event.actor().displayName());
        args.add(event.target() == null ? null : event.target().displayName());
        for (int i = 0; event.metadata().containsKey(ActionExecutor.AUDIT_ARG_PREFIX + i); i++) {
            args.add(arg(messages, String.valueOf(event.metadata().get(ActionExecutor.AUDIT_ARG_PREFIX + i))));
        }
        return fits(messages.get(key), args) ? ComponentMessages.render(messages.get(key, args.toArray())) : null;
    }

    /**
     * A stored value as lines of an item's description, with its own line
     * breaks. What was planned can be twenty commands long.
     */
    static List<String> lines(String value) {
        List<String> lines = new ArrayList<>();
        for (String part : value.split("\\R")) {
            String rest = part;
            while (rest.length() > LINE) {
                int space = rest.lastIndexOf(' ', LINE);
                int end = space <= 0 ? LINE : space;
                lines.add(rest.substring(0, end));
                rest = rest.substring(end).stripLeading();
            }
            lines.add(rest);
        }
        return lines;
    }

    /** Whether the stored metadata key is one of the sentence's values - not shown again among the details. */
    static boolean isArg(String metadataKey) {
        return metadataKey.startsWith(ActionExecutor.AUDIT_ARG_PREFIX) || metadataKey.equals(AuditDetails.NUMBER);
    }

    private static String base(AuditEvent event) {
        return "audit.entry." + event.type().key().namespace() + "." + event.type().key().name().replace('.', '-');
    }

    /** Every placeholder the template uses has a value. */
    private static boolean fits(String template, List<Object> args) {
        Matcher matcher = PLACEHOLDER.matcher(template);
        while (matcher.find()) {
            int index = Integer.parseInt(matcher.group(1));
            if (index >= args.size() || args.get(index) == null) {
                return false;
            }
        }
        return true;
    }

    /** {@code lang:<key>} becomes the client's translation, {@code text:<key>} a text from the language files. */
    private static Object arg(MessageService messages, String value) {
        String lower = value.toLowerCase(Locale.ROOT);
        if (lower.startsWith("lang:") && KEY.matcher(value.substring(5)).matches()) {
            return MessageService.markup("<lang:" + value.substring(5) + ">");
        }
        if (lower.startsWith("text:") && KEY.matcher(value.substring(5)).matches()) {
            MessageKey key = MessageKey.of(value.substring(5));
            return messages.has(key) ? MessageService.markup(messages.get(key)) : withoutText(key);
        }
        return value;
    }

    /** What the key of a text is about: "backup world" of {@code backup.tasks.backup-world.name}, whose extension is gone. */
    private static String withoutText(MessageKey key) {
        List<String> parts = new ArrayList<>(List.of(key.value().split("\\.")));
        while (parts.size() > 1 && GENERIC.contains(parts.getLast())) {
            parts.removeLast();
        }
        return parts.getLast().replace('-', ' ').replace('_', ' ');
    }
}
