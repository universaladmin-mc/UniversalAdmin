package dev.universaladmin.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** The buttons about one player that a page has no room for, mostly those of extensions - behind a button "More (3)". */
public final class MorePlayerButtonsPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("players.more");

    private final PlayerRef target;
    private final List<PlayerMenuEntry> entries;
    private final PlayerMenuButtons buttons;

    private MorePlayerButtonsPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, PlayerRef target,
            List<PlayerMenuEntry> entries) {
        super(ID, framework, messages);
        this.target = target;
        this.entries = List.copyOf(entries);
        this.buttons = new PlayerMenuButtons(messages, scheduler);
    }

    /** The button that leads to {@code entries}. */
    public static GuiButton button(GuiFramework framework, MessageService messages, TaskScheduler scheduler, PlayerRef target,
            List<PlayerMenuEntry> entries) {
        MorePlayerButtonsPage page = new MorePlayerButtonsPage(framework, messages, scheduler, target, entries);
        return GuiButton.of(GuiItem.of(Material.BUNDLE, page.text("gui.more-buttons", entries.size())), click -> click.open(page));
    }

    /** Every button here has its own permission; with none of them left there is nothing to see. */
    @Override
    protected boolean mayOpen(Player viewer) {
        return entries.stream().anyMatch(entry -> entry.permission() == null || hasOneOf(viewer, entry.permission()));
    }

    @Override
    protected Component title(Player viewer) {
        return text("gui.more-buttons-title", target.name());
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        int slot = GuiLayout.CONTENT_START_SLOT;
        for (PlayerMenuEntry entry : entries) {
            if (slot > GuiLayout.CONTENT_END_SLOT) {
                return;
            }
            buttons.place(context.view(), slot++, entry, context.viewer(), target);
        }
    }
}
