package dev.universaladmin.gui;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.scheduler.TaskScheduler;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import java.util.function.Predicate;
import java.util.stream.Stream;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * What a row of buttons has no room for, behind "More (3)" at its end - with
 * enough extensions every row is too short, and what is left out without a
 * word nobody misses until they need it.
 */
public final class MoreButtonsPage extends AbstractListGuiPage<GuiButton> {

    private static final GuiPageId ID = GuiPageId.core("more-buttons");

    /**
     * The row this page continues.
     *
     * @param title   what is in the row
     * @param openTo  who may see the page the row is on
     * @param buttons every button of the row for a viewer, also those that fit
     */
    public record Row(Component title, Predicate<Player> openTo, Function<Player, List<GuiButton>> buttons) {
    }

    private final Row row;
    private final int room;

    private MoreButtonsPage(GuiFramework framework, MessageService messages, TaskScheduler scheduler, Row row, int room) {
        super(ID, framework, messages, scheduler);
        this.row = row;
        this.room = room;
    }

    /** The buttons of {@code row} if they fit into {@code room} places, otherwise as many as leave one for "More". */
    public static List<GuiButton> fit(
            GuiFramework framework, MessageService messages, TaskScheduler scheduler, Player viewer, Row row, int room) {
        List<GuiButton> all = visible(row, viewer);
        int left = left(all.size(), room);
        if (left == 0) {
            return all;
        }
        MoreButtonsPage page = new MoreButtonsPage(framework, messages, scheduler, row, room);
        GuiButton more = GuiButton.of(GuiItem.of(Material.BUNDLE, page.text("gui.more-buttons", left),
                List.of(page.text("gui.hint.open"))), click -> click.open(page));
        return Stream.concat(all.stream().limit(all.size() - left), Stream.of(more)).toList();
    }

    /** How many of {@code buttons} are not in a row with {@code room} places: none, or two and more - "More" takes one itself. */
    static int left(int buttons, int room) {
        return buttons <= room ? 0 : buttons - room + 1;
    }

    /**
     * How many of {@code available} rows each group gets: one for each that
     * has buttons at all, and what is left goes to those with more than fit
     * into one, from the top.
     */
    static int[] rows(int[] buttons, int perRow, int available) {
        int[] rows = new int[buttons.length];
        int free = available;
        for (int group = 0; group < buttons.length && free > 0; group++) {
            if (buttons[group] > 0) {
                rows[group] = 1;
                free--;
            }
        }
        for (int group = 0; group < buttons.length; group++) {
            while (free > 0 && rows[group] > 0 && rows[group] * perRow < buttons[group]) {
                rows[group]++;
                free--;
            }
        }
        return rows;
    }

    private static List<GuiButton> visible(Row row, Player viewer) {
        return row.buttons().apply(viewer).stream().filter(button -> button.isVisibleTo(viewer)).toList();
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return row.openTo().test(viewer);
    }

    @Override
    protected Component title(Player viewer) {
        return row.title();
    }

    @Override
    protected CompletableFuture<List<GuiButton>> loadItems(Player viewer) {
        List<GuiButton> all = visible(row, viewer);
        return CompletableFuture.completedFuture(all.subList(all.size() - left(all.size(), room), all.size()));
    }

    @Override
    protected GuiItem render(GuiButton button) {
        return button.item();
    }

    @Override
    protected void onSelect(GuiClickContext context, GuiButton button) {
        button.handle(context);
    }
}
