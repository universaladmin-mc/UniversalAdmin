package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.AuditDetails;
import dev.universaladmin.audit.AuditEvent;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.settings.SettingTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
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

    private AuditTexts() {
    }

    /** With "on" or "off" behind it if the action was a switch and the entry knows which way it went. */
    public static Component title(MessageService messages, AuditEvent event) {
        MessageKey key = MessageKey.of(base(event) + ".title");
        Component title = !messages.has(key) ? Component.text(event.type().toString())
                : PLACEHOLDER.matcher(messages.get(key)).find() ? filled(messages, key, event).orElseGet(() -> Component.text(event.type().toString()))
                : ComponentMessages.render(messages.get(key));
        return switched(messages, event).isPresent() ? GuiSwitch.name(messages, "on".equals(state(event)), title) : title;
    }

    public static Component sentence(MessageService messages, AuditEvent event) {
        Optional<Component> about = filled(messages, MessageKey.of(base(event) + ".text-number"), event);
        if (about.isPresent()) {
            return about.get();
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
        MessageKey key = switched(messages, event).orElseGet(() -> MessageKey.of(base(event) + ".text"));
        return filled(messages, key, event).orElseGet(() -> Component.text(event.actor().displayName() + ": " + event.summary()));
    }

    /** The text with who, whom and the entry's values in it - empty if there is no such text or a value is missing. */
    private static Optional<Component> filled(MessageService messages, MessageKey key, AuditEvent event) {
        if (!messages.has(key)) {
            return Optional.empty();
        }
        List<Object> args = new ArrayList<>();
        args.add(event.actor().displayName());
        args.add(event.target() == null ? null : event.target().displayName());
        for (int i = 0; event.metadata().containsKey(ActionExecutor.AUDIT_ARG_PREFIX + i); i++) {
            args.add(arg(messages, event, String.valueOf(event.metadata().get(ActionExecutor.AUDIT_ARG_PREFIX + i))));
        }
        return fits(messages.get(key), args) ? Optional.of(ComponentMessages.render(messages.get(key, args.toArray()))) : Optional.empty();
    }

    /** The sentence that says which way it was switched: {@code .text-on} or {@code .text-off}. */
    private static Optional<MessageKey> switched(MessageService messages, AuditEvent event) {
        String state = state(event);
        return Optional.ofNullable(state).map(now -> MessageKey.of(base(event) + ".text-" + now)).filter(messages::has);
    }

    /** {@code on}, {@code off}, or {@code null} if the action switched nothing or the entry is from before 2.5. */
    private static String state(AuditEvent event) {
        Object state = event.metadata().get(ActionExecutor.AUDIT_STATE);
        return "on".equals(state) || "off".equals(state) ? state.toString() : null;
    }

    /** Whether the sentence says it already - then it is not shown again among the details. */
    static boolean isArg(String metadataKey) {
        return metadataKey.startsWith(ActionExecutor.AUDIT_ARG_PREFIX) || metadataKey.equals(ActionExecutor.AUDIT_STATE)
                || metadataKey.equals(AuditDetails.NUMBER);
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

    private static Object arg(MessageService messages, AuditEvent event, String value) {
        // A setting is stored by its path, which is what it is called in config.yml - not in the menu.
        boolean setting = event.target() != null && AuditValues.SETTING.equals(event.target().type()) && value.equals(event.target().id());
        return setting ? SettingTexts.name(messages, value) : arg(messages, value);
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
