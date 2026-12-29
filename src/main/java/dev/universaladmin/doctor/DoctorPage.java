package dev.universaladmin.doctor;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.command.builtin.CorePermissions;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.health.HealthStatus;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin doctor} as a menu: a red or yellow pane for everything that
 * wants attention, worst first, and one green pane for all that is well.
 */
public final class DoctorPage extends AbstractListGuiPage<List<DoctorLine>> {

    public static final GuiPageId ID = GuiPageId.core("server.doctor");

    private final TaskScheduler scheduler;
    private final ActionExecutor actions;

    DoctorPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, ActionExecutor actions) {
        super(ID, framework, messages, scheduler);
        this.scheduler = scheduler;
        this.actions = actions;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, CorePermissions.DOCTOR);
    }

    @Override
    protected Component title(Player viewer) {
        return text("doctor.gui.title");
    }

    /** One entry per finding, then all that is well as one. */
    @Override
    protected CompletableFuture<List<List<DoctorLine>>> loadItems(Player viewer) {
        return actions.<Void, DoctorReport>execute(DoctorActions.RUN, GuiActions.contextFor(viewer), null).thenApply(result -> {
            if (!(result instanceof ActionResult.Success<DoctorReport> success)) {
                throw new IllegalStateException("Not allowed or failed: " + result);
            }
            List<List<DoctorLine>> panes = new ArrayList<>();
            success.value().findings().forEach(finding -> panes.add(List.of(finding)));
            if (!success.value().fine().isEmpty()) {
                panes.add(success.value().fine());
            }
            return panes;
        });
    }

    @Override
    protected GuiItem render(List<DoctorLine> pane) {
        DoctorTexts texts = DoctorTexts.forViewer(messages);
        HealthStatus status = pane.getFirst().result().status();
        if (status == HealthStatus.OK) {
            List<String> lines = pane.stream().map(line -> texts.name(line) + ": " + texts.text(line)).toList();
            return GuiItem.glass(GuiGlass.LIME, text("doctor.gui.fine", texts.status(status), pane.size()), lore(lines));
        }
        DoctorLine finding = pane.getFirst();
        boolean fail = status == HealthStatus.FAIL;
        return GuiItem.glass(fail ? GuiGlass.RED : GuiGlass.YELLOW,
                text(fail ? "doctor.gui.fail" : "doctor.gui.warn", texts.status(status), texts.name(finding)),
                lore(List.of(texts.text(finding))));
    }

    @Override
    protected void renderControls(GuiRenderContext context) {
        Player viewer = context.viewer();
        context.view().place(GuiLayout.TOOL_RIGHT_3, new GuiButton(
                GuiItem.of(Material.WRITABLE_BOOK, text("doctor.gui.report"), lore(List.of(DoctorTexts.forViewer(messages)
                        .plain(MessageKey.of("doctor.gui.report-lore"))))),
                CorePermissions.DOCTOR,
                click -> GuiActions.runAndReport(actions, scheduler, messages, viewer, DoctorActions.REPORT, null, null, () -> { })), viewer);
    }

    private static List<Component> lore(List<String> texts) {
        return texts.stream().flatMap(text -> GuiLore.wrap(Component.text(text, NamedTextColor.GRAY)).stream()).toList();
    }
}
