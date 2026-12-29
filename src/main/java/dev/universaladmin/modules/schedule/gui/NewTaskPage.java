package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.TaskKind;
import java.util.ArrayList;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Step 1 of a new task: what should happen? Suggestions below, for a start with everything filled in. */
final class NewTaskPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("schedule.new");

    private final ScheduleGui gui;

    NewTaskPage(ScheduleGui gui) {
        super(ID, gui.framework(), gui.messages());
        this.gui = gui;
    }

    @Override
    protected Component title(Player viewer) {
        return text("schedule.gui.new-title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        List<GuiButton> kinds = new ArrayList<>();
        for (TaskKind kind : TaskKind.values()) {
            if (!gui.mayUse(viewer, kind)) {
                continue;
            }
            Component name = text("schedule.gui.kind", messages.get(MessageKey.of(kind.messageKey() + ".name")));
            Component description = text(kind.messageKey() + ".description");
            if (gui.rules().exists(kind)) {
                kinds.add(new GuiButton(GuiItem.of(kind.icon(), name, List.of(description, text("schedule.gui.click-choose"))),
                        SchedulePermissions.MANAGE, ctx -> new TaskForms(gui, ctx.viewer()).create(kind)));
            } else {
                // Shown, not hidden: otherwise nobody finds out that it exists.
                kinds.add(GuiButton.display(GuiItem.of(Material.BARRIER, name, List.of(description,
                        text(kind == TaskKind.COMMANDS ? "schedule.gui.kind-commands-off" : "schedule.gui.kind-off")))));
            }
        }
        GuiRows.place(context.view(), viewer, 0, 0, GuiGlass.LIGHT_BLUE, text("schedule.gui.row-kinds"), kinds);
        GuiRows.place(context.view(), viewer, 2, 0, GuiGlass.LIME, text("schedule.gui.row-suggestions"), Suggestion.buttons(gui, viewer));
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiButton.of(
                GuiItem.of(Material.CLOCK, text("schedule.gui.all-tasks")), ctx -> gui.openHome(ctx.viewer())), viewer);
    }
}
