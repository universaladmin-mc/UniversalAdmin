package dev.universaladmin.modules.auditlog.gui;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.module.ModuleRegistry;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;

/** An {@link AuditLogFilter} in words: "by Sarah_K", "to Ben", "Moderation", "yesterday". */
final class AuditFilterTexts {

    private AuditFilterTexts() {
    }

    static String summary(MessageService messages, ModuleRegistry modules, AuditLogFilter filter) {
        return String.join(", ", parts(messages, modules, filter));
    }

    /** One per part that is set, without markup. */
    static List<String> parts(MessageService messages, ModuleRegistry modules, AuditLogFilter filter) {
        List<String> parts = new ArrayList<>();
        if (filter.who() != null) {
            parts.add(text(messages, "audit.gui.filter.by", filter.who().name()));
        }
        if (filter.whom() != null) {
            parts.add(text(messages, "audit.gui.filter.about", filter.whom().name()));
        }
        if (filter.module() != null) {
            parts.add(PlainTextComponentSerializer.plainText().serialize(AuditModules.name(messages, modules, filter.module())));
        }
        if (filter.period() != AuditLogFilter.Period.ALL) {
            parts.add(text(messages, "audit.gui.filter.during." + filter.period().name().toLowerCase(Locale.ROOT)));
        }
        if (filter.failuresOnly()) {
            parts.add(text(messages, "audit.gui.filter.failures"));
        }
        return parts;
    }

    private static String text(MessageService messages, String key, Object... args) {
        return messages.get(MessageKey.of(key), args);
    }
}
