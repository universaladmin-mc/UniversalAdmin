package dev.universaladmin.update;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.TextLines;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingsService;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin update} as a menu, reached from the Server page: a pane per
 * plugin, a click installs that one, the last item installs all of them.
 */
public final class UpdatesPage extends AbstractListGuiPage<UpdatesPage.Row> {

    public static final GuiPageId ID = GuiPageId.core("server.updates");

    /** @param entry a plugin of {@code list}, {@code null} for the item that installs everything in it */
    record Row(UpdateEntry entry, UpdateList list) {
    }

    private final TaskScheduler scheduler;
    private final ActionExecutor actions;
    private final SettingsService settings;
    private final UpdateTexts texts;

    public UpdatesPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, ActionExecutor actions,
            SettingsService settings, UpdateTexts texts) {
        super(ID, framework, messages, scheduler);
        this.scheduler = scheduler;
        this.actions = actions;
        this.settings = settings;
        this.texts = texts;
    }

    @Override
    protected Component title(Player viewer) {
        return text("update.gui.title");
    }

    @Override
    protected CompletableFuture<List<Row>> loadItems(Player viewer) {
        return actions.<Void, UpdateList>execute(CheckUpdatesAction.ID, GuiActions.contextFor(viewer), null).thenApply(result -> {
            if (!(result instanceof ActionResult.Success<UpdateList> success)) {
                throw new IllegalStateException("Not allowed or failed: " + result);
            }
            UpdateList list = success.value();
            List<Row> rows = new ArrayList<>(list.entries().stream().map(entry -> new Row(entry, list)).toList());
            if (list.installable().size() > 1) {
                rows.add(new Row(null, list));
            }
            return rows;
        });
    }

    @Override
    protected GuiItem render(Row row) {
        if (row.entry() == null) {
            return GuiItem.of(Material.NETHER_STAR, text("update.gui.all", row.list().installable().size()), List.of(text("update.gui.all-lore")));
        }
        UpdateEntry entry = row.entry();
        List<Component> lore = new ArrayList<>();
        lore.add(text("update.gui.installed", entry.installed()));
        if (entry.status() != UpdateEntry.Status.CURRENT && entry.release() != null) {
            lore.add(text("update.gui.newest", entry.newest()));
        }
        if (entry.newMajor()) {
            lore.add(text("update.gui.major"));
        }
        if (entry.withCore()) {
            lore.addAll(withCore(row.list()));
        }
        if (entry.withdrawn() != null) {
            lore.addAll(withdrawn(entry));
        }
        if (!entry.target().running()) {
            lore.add(text("update.gui.switched-off"));
        }
        if (entry.target().isCore()) {
            lore.addAll(stops(row.list().stopped()));
        }
        GuiGlass colour = switch (entry.status()) {
            case CURRENT -> {
                lore.add(text("update.gui.current"));
                yield GuiGlass.LIME;
            }
            case AVAILABLE -> {
                lore.add(text(entry.withCore() ? "update.gui.click-install-both" : "update.gui.click-install"));
                yield GuiGlass.YELLOW;
            }
            case WAITING -> {
                lore.add(text("update.gui.waiting"));
                yield GuiGlass.LIGHT_BLUE;
            }
            case BLOCKED -> {
                lore.add(text("update.gui.blocked"));
                lore.addAll(reason(entry));
                yield GuiGlass.RED;
            }
            case UNKNOWN -> {
                lore.add(text("update.gui.unknown"));
                lore.addAll(reason(entry));
                yield GuiGlass.RED;
            }
        };
        if (hasNews(entry)) {
            lore.add(text("update.gui.click-notes"));
        }
        return GuiItem.glass(colour, text("update.gui.name", entry.name()), lore);
    }

    /** What the new UniversalAdmin would switch off, two lines each. */
    private List<Component> stops(List<StoppedExtension> extensions) {
        return extensions.stream().flatMap(extension -> Stream.of(
                text("update.gui.stops", extension.name(), extension.installed()),
                text("update.gui.stops-oldest", extension.oldest()))).toList();
    }

    /** The UniversalAdmin that comes along, with its version: it could be a new major one, too. */
    private List<Component> withCore(UpdateList list) {
        return List.of(text("update.gui.with-core"), change(list.core().orElseThrow()));
    }

    /** What waits is not offered any more, and what can be done about it. */
    private List<Component> withdrawn(UpdateEntry entry) {
        return List.of(text("update.gui.withdrawn", entry.withdrawn().version()),
                entry.status() == UpdateEntry.Status.WAITING ? text("update.gui.withdrawn-delete", entry.withdrawn().file().toString())
                        : text("update.gui.withdrawn-replace"));
    }

    private List<Component> reason(UpdateEntry entry) {
        return TextLines.wrap(entry.problem().plainText(messages)).stream().<Component>map(line -> Component.text(line, NamedTextColor.GRAY)).toList();
    }

    private static boolean hasNews(UpdateEntry entry) {
        return entry.status() != UpdateEntry.Status.CURRENT && entry.releaseNotes().isPresent();
    }

    @Override
    protected void onSelect(GuiClickContext context, Row row) {
        Player viewer = context.viewer();
        UpdateEntry entry = row.entry();
        if (entry == null) {
            confirm(viewer, null, changes(row));
        } else if (context.clickType() == GuiClickType.RIGHT) {
            if (hasNews(entry)) {
                viewer.sendMessage(text("update.gui.notes", entry.name(), entry.newest(), entry.releaseNotes().orElseThrow()));
            }
        } else if (entry.status() == UpdateEntry.Status.AVAILABLE) {
            confirm(viewer, entry.name(), changes(row));
        }
    }

    /** What the question before the installation lists: everything that would be another version afterwards, and what would not run any more. */
    List<Component> changes(Row row) {
        UpdateList list = row.list();
        UpdateEntry entry = row.entry();
        if (entry == null) {
            List<Component> all = new ArrayList<>(list.installable().stream().map(this::change).toList());
            all.addAll(stops(list.stopped().stream().filter(extension -> !list.offersNewerOf(extension)).toList()));
            return all;
        }
        List<Component> changes = new ArrayList<>(List.of(change(entry)));
        if (entry.withCore()) {
            changes.addAll(withCore(list));
        }
        if (entry.target().isCore() || entry.withCore()) {
            changes.addAll(stops(list.stopped().stream().filter(extension -> !entry.name().equals(extension.name()) || !list.offersNewerOf(extension)).toList()));
        }
        return changes;
    }

    private Component change(UpdateEntry entry) {
        return text(entry.newMajor() ? "update.gui.change-major" : "update.gui.change", entry.name(), entry.installed(), entry.newest());
    }

    private void confirm(Player viewer, String plugin, List<Component> changes) {
        if (!settings.get(CoreSettings.GUI_CONFIRMATIONS)) {
            install(viewer, plugin);
            return;
        }
        List<Component> description = new ArrayList<>(changes);
        description.add(text("update.gui.all-lore"));
        ConfirmationDialog.open(viewer, framework, messages, text("update.gui.confirm"), description,
                ConfirmationDialog.DangerLevel.WARNING, confirmed -> install(viewer, plugin), GuiClickContext::back);
    }

    /** A new release or an old list changes what is on this page, so it is opened again whatever comes back. */
    private void install(Player viewer, String plugin) {
        ActionContext context = GuiActions.contextFor(viewer);
        viewer.sendMessage(text("command.update.downloading"));
        Runnable reopen = GuiActions.ifStillThere(viewer, () -> this.open(viewer));
        actions.<String, List<UpdateApplyResult>>execute(ApplyUpdateAction.ID, context, plugin)
                .whenComplete((result, error) -> scheduler.runOnMainThread(() -> {
                    if (!viewer.isOnline()) {
                        return;
                    }
                    LocaleScope.run(messages.localeOf(viewer), () -> {
                        if (error == null && result instanceof ActionResult.Success<List<UpdateApplyResult>> success) {
                            texts.results(messages, success.value(), context.actor(), true)
                                    .forEach(line -> viewer.sendMessage(ComponentMessages.render(line)));
                        } else if (error == null) {
                            GuiActions.report(viewer, messages, result, MessageKey.of("command.done"));
                        } else {
                            viewer.sendMessage(text("gui.error"));
                        }
                    });
                    reopen.run();
                }));
    }
}
