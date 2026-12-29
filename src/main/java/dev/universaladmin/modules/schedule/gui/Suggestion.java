package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.TaskAction;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.modules.schedule.TaskKind;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.stream.IntStream;
import org.bukkit.entity.Player;

/**
 * What most servers plan first, ready to be confirmed: the forms open filled
 * in, texts in the language of whoever creates it. Texts are
 * {@code schedule.suggestion.<id>.*}.
 */
enum Suggestion {

    RESTART(TaskKind.RESTART) {
        @Override
        TaskDraft draft(MessageService messages) {
            return new TaskDraft(name(messages), null, new SchedulePlan.Daily(List.of(LocalTime.of(4, 0))),
                    new TaskAction.Shutdown(true, TaskForms.DEFAULT_WARNINGS));
        }
    },
    TIPS(TaskKind.ANNOUNCEMENT) {
        @Override
        TaskDraft draft(MessageService messages) {
            List<String> tips = IntStream.rangeClosed(1, 3)
                    .mapToObj(number -> messages.get(MessageKey.of("schedule.suggestion.tips.text-" + number))).toList();
            return new TaskDraft(name(messages), null, new SchedulePlan.Every(20),
                    new TaskAction.Announcement(TaskAction.Channel.CHAT, tips, TaskAction.Order.IN_TURN, 1, null));
        }
    },
    LAG(TaskKind.CLEAR_ENTITIES) {
        @Override
        TaskDraft draft(MessageService messages) {
            return new TaskDraft(name(messages), null, new SchedulePlan.Every(60),
                    new TaskAction.ClearEntities(TaskAction.EntityGroup.ITEMS, null, TaskForms.DEFAULT_CLEAR_WARNING));
        }
    };

    private final TaskKind kind;

    Suggestion(TaskKind kind) {
        this.kind = kind;
    }

    abstract TaskDraft draft(MessageService messages);

    private String key() {
        return "schedule.suggestion." + name().toLowerCase(Locale.ROOT);
    }

    String name(MessageService messages) {
        return messages.get(MessageKey.of(key() + ".name"));
    }

    /** Those the viewer could create here. */
    static List<GuiButton> buttons(ScheduleGui gui, Player viewer) {
        return Arrays.stream(values())
                .filter(suggestion -> gui.rules().exists(suggestion.kind) && gui.mayUse(viewer, suggestion.kind))
                .map(suggestion -> new GuiButton(GuiItem.of(suggestion.kind.icon(),
                        gui.text("schedule.gui.suggestion", suggestion.name(gui.messages())),
                        List.of(gui.text(suggestion.key() + ".description"), gui.text("schedule.gui.suggestion-hint"))),
                        SchedulePermissions.MANAGE,
                        ctx -> new TaskForms(gui, ctx.viewer()).create(suggestion.draft(gui.messages()))))
                .toList();
    }
}
