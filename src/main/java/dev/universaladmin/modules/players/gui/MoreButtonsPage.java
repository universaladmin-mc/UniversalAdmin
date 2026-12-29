package dev.universaladmin.modules.players.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.PlayerMenuButtons;
import dev.universaladmin.gui.PlayerMenuEntry;
import java.util.List;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** The buttons of extensions about one player, when there are more than a profile has room for. */
final class MoreButtonsPage extends AbstractGuiPage {

    private static final GuiPageId ID = GuiPageId.core("players.more");

    private final PlayerRef target;
    private final List<PlayerMenuEntry> entries;
    private final PlayerMenuButtons buttons;

    MoreButtonsPage(PlayerGuiContext ctx, PlayerRef target, List<PlayerMenuEntry> entries) {
        super(ID, ctx.framework(), ctx.messages());
        this.target = target;
        this.entries = List.copyOf(entries);
        this.buttons = new PlayerMenuButtons(ctx.messages(), ctx.scheduler());
    }

    @Override
    protected Component title(Player viewer) {
        return text("players.gui.profile.more-title", target.name());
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
