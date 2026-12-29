package dev.universaladmin.modules.moderation.templates;

import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;

/** How a template step reads for staff ("Mute for 1 hour", "Ban for ever") - the same in menus, commands and replies. */
public final class TemplateTexts {

    private TemplateTexts() {
    }

    public static String step(MessageService messages, TemplateStep step) {
        return switch (step.kind()) {
            case WARN -> messages.get(MessageKey.of("moderation.template.step.warn"));
            case KICK -> messages.get(MessageKey.of("moderation.template.step.kick"));
            case MUTE -> {
                String key = switch (step.muteKind()) {
                    case CHAT -> "moderation.template.step.chatmute";
                    case VOICE -> "moderation.template.step.voicemute";
                    case FULL -> "moderation.template.step.mute";
                };
                yield step.permanent()
                        ? messages.get(MessageKey.of(key + "-permanent"))
                        : messages.get(MessageKey.of(key), Durations.written(messages, step.duration()));
            }
            case BAN -> step.permanent()
                    ? messages.get(MessageKey.of("moderation.template.step.ban-permanent"))
                    : messages.get(MessageKey.of("moderation.template.step.ban"), Durations.written(messages, step.duration()));
        };
    }
}
