package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.SchedulePlan;
import dev.universaladmin.modules.schedule.TaskDraft;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskOptions;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import org.bukkit.entity.Player;

/**
 * What most servers plan first, ready to be confirmed: the forms open filled
 * in with the usual options of the kind. Texts are
 * {@code schedule.suggestion.<id>.*}.
 */
enum Suggestion {

    RESTART("restart", new SchedulePlan.Daily(List.of(LocalTime.of(4, 0)))),
    TIPS("announcement", new SchedulePlan.Every(20)) {
        /** With texts, in the language of whoever creates it. */
        @Override
        TaskOptions options(TaskKind kind, MessageService messages) {
            return kind.usual().with("texts", IntStream.rangeClosed(1, 3)
                    .mapToObj(number -> messages.get(MessageKey.of("schedule.suggestion.tips.text." + number)))
                    .collect(Collectors.joining("\n")));
        }
    },
    LAG("clear-entities", new SchedulePlan.Every(60));

    private final Key kind;
    private final SchedulePlan plan;

    Suggestion(String kind, SchedulePlan plan) {
        this.kind = Key.core(kind);
        this.plan = plan;
    }

    TaskOptions options(TaskKind kind, MessageService messages) {
        return kind.usual();
    }

    private String key() {
        return "schedule.suggestion." + name().toLowerCase(Locale.ROOT);
    }

    /** Those the viewer could create here. */
    static List<GuiButton> buttons(ScheduleGui gui, Player viewer) {
        List<GuiButton> buttons = new ArrayList<>();
        for (Suggestion suggestion : values()) {
            gui.rules().kind(suggestion.kind).filter(kind -> kind.unavailable().isEmpty() && gui.mayUse(viewer, kind))
                    .ifPresent(kind -> buttons.add(suggestion.button(gui, kind)));
        }
        return buttons;
    }

    private GuiButton button(ScheduleGui gui, TaskKind offered) {
        MessageService messages = gui.messages();
        String name = messages.get(MessageKey.of(key() + ".name"));
        return new GuiButton(GuiItem.of(offered.icon(), gui.text("schedule.gui.suggestion", name),
                List.of(gui.text(key() + ".description"), gui.text("schedule.gui.suggestion-hint"))),
                SchedulePermissions.MANAGE,
                ctx -> new TaskForms(gui, ctx.viewer()).create(
                        new TaskDraft(name, gui.usualServer(ctx.viewer()), plan, kind, options(offered, messages))));
    }
}
