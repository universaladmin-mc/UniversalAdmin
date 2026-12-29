package dev.universaladmin.modules.schedule.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.modules.schedule.SchedulePermissions;
import dev.universaladmin.modules.schedule.TaskDraft;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Step 2 of a task: when should it happen? Four kinds of plan, each with its own short form. */
final class PlanPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("schedule.when");
    private static final Map<TaskForms.PlanKind, Material> ICONS = Map.of(
            TaskForms.PlanKind.EVERY, Material.REPEATER,
            TaskForms.PlanKind.DAILY, Material.CLOCK,
            TaskForms.PlanKind.WEEKLY, Material.BOOKSHELF,
            TaskForms.PlanKind.ONCE, Material.FIREWORK_ROCKET);

    private final ScheduleGui gui;
    private final TaskForms forms;
    private final TaskDraft draft;

    PlanPage(ScheduleGui gui, TaskForms forms, TaskDraft draft) {
        super(ID, gui.framework(), gui.messages());
        this.gui = gui;
        this.forms = forms;
        this.draft = draft;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, SchedulePermissions.MANAGE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("schedule.gui.when-title", draft.name());
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        Player viewer = context.viewer();
        int slot = 10;
        for (TaskForms.PlanKind kind : TaskForms.PlanKind.values()) {
            List<Component> lore = new ArrayList<>();
            lore.add(text("schedule.gui.plan-hint." + kind.id()));
            boolean current = draft.plan() != null && TaskForms.PlanKind.of(draft.plan()) == kind;
            if (current) {
                lore.add(text("schedule.gui.plan-current", gui.texts().plan(draft.plan())));
            }
            lore.add(text(current ? "gui.hint.change" : "gui.hint.choose"));
            context.view().place(GuiLayout.contentSlot(slot), new GuiButton(
                    GuiItem.of(ICONS.get(kind), text("schedule.gui.plan." + kind.id()), lore).glint(current),
                    SchedulePermissions.MANAGE, ctx -> forms.askPlan(draft, kind)), viewer);
            slot += 2;
        }
        context.view().place(GuiLayout.TOOL_LEFT_1, GuiButton.of(
                GuiItem.of(Material.BARRIER, text("gui.cancel")), ctx -> forms.cancel()), viewer);
    }
}
