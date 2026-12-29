package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiGlass;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiRows;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.MoreButtonsPage;
import dev.universaladmin.modules.settings.SettingsPermissions;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingTexts;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Settings: a row per {@link SettingsTopic.Group}, a button
 * per {@link SettingsTopic}, and in the last row the settings of extensions.
 * What waits for a restart is behind the button in the top right. The topic
 * of a module that is switched off stays where it is, grey.
 */
public final class SettingsHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("settings.home");

    /** The page of the chat protection has all its rules on one screen; its settings are not listed a second time. */
    private static final GuiPageId CHAT_PROTECTION = GuiPageId.core("chat.protection");
    private static final PermissionNode CHAT_PROTECTION_PERMISSION = PermissionNode.core("chat.protection.manage");
    private static final int WAITING_SLOT = GuiLayout.CONTENT_START_SLOT + GuiLayout.COLUMNS - 1;
    private static final int EXTENSIONS_SLOT = GuiLayout.CONTENT_START_SLOT + 4 * GuiLayout.COLUMNS;
    private static final int EXTENSIONS_SHOWN = GuiLayout.COLUMNS - 1;

    private final SettingsGuiContext ctx;

    public SettingsHomePage(SettingsGuiContext ctx) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, SettingsPermissions.MANAGE);
    }

    @Override
    protected Component title(Player viewer) {
        return text("settings.gui.home.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        List<SettingDefinition<?>> settings = ctx.offered();
        Map<SettingsTopic, List<SettingDefinition<?>>> topics = SettingsTopic.sorted(settings);

        for (SettingsTopic.Group group : SettingsTopic.Group.values()) {
            List<GuiButton> buttons = new ArrayList<>();
            for (SettingsTopic topic : SettingsTopic.values()) {
                if (topic.group() == group) {
                    button(topic, topics.getOrDefault(topic, List.of()), viewer).ifPresent(buttons::add);
                }
            }
            GuiRows.place(view, viewer, group.ordinal(), 0, glass(group),
                    text("settings.gui.home.group." + group.name().toLowerCase(Locale.ROOT)), buttons);
        }
        view.place(WAITING_SLOT, waiting(), viewer);
        renderExtensions(view, viewer);
    }

    /** Empty for a topic whose module this version does not have. */
    private Optional<GuiButton> button(SettingsTopic topic, List<SettingDefinition<?>> settings, Player viewer) {
        Component name = text("settings.topic." + topic.id() + ".name");
        if (settings.isEmpty()) {
            return topic.moduleSwitch().filter(path -> ctx.registry().byPath(path).isPresent())
                    .map(path -> GuiButton.of(GuiItem.of(topic.icon(), name), click -> { })
                            .unavailable(text("settings.gui.home.module-off", SettingTexts.name(messages, path))));
        }
        List<Component> lore = new ArrayList<>(wrapped("settings.topic." + topic.id() + ".description"));
        lore.add(text("gui.hint.open"));
        GuiItem item = GuiItem.of(topic.icon(), name, lore);
        if (topic == SettingsTopic.CHAT_PROTECTION && viewer.hasPermission(CHAT_PROTECTION_PERMISSION.value())
                && ctx.pages().get(CHAT_PROTECTION).isPresent()) {
            return Optional.of(GuiButton.of(item, click -> ctx.pages().get(CHAT_PROTECTION).ifPresent(click::open)));
        }
        return Optional.of(GuiButton.of(item, click -> click.open(new SettingsSectionPage(ctx, topic))));
    }

    private GuiButton waiting() {
        int count = ctx.settings().waitingForRestart().size();
        if (count == 0) {
            return GuiButton.display(GuiItem.of(Material.CLOCK, text("settings.gui.waiting.title"))
                    .unavailable(text("settings.gui.waiting.none")));
        }
        return GuiButton.of(GuiItem.of(Material.CLOCK, text("settings.gui.waiting.button", count),
                List.of(text("settings.gui.waiting.button-hint"), text("gui.hint.open"))).amount(count).glint(true),
                click -> click.open(new WaitingForRestartPage(ctx)));
    }

    /** An extension usually has one section. */
    private void renderExtensions(GuiView view, Player viewer) {
        Component label = text("settings.gui.home.group.extensions");
        List<GuiButton> buttons = MoreButtonsPage.fit(framework, messages, ctx.scheduler(), viewer,
                new MoreButtonsPage.Row(label, this::mayOpen, who -> extensions()), EXTENSIONS_SHOWN);
        if (buttons.isEmpty()) {
            return;
        }
        view.place(EXTENSIONS_SLOT, GuiItem.glass(GuiGlass.PURPLE, label, List.of()));
        for (int i = 0; i < buttons.size(); i++) {
            view.place(EXTENSIONS_SLOT + 1 + i, buttons.get(i), viewer);
        }
    }

    private List<GuiButton> extensions() {
        return SettingsTopic.others(ctx.offered()).keySet().stream()
                .map(section -> GuiButton.of(GuiItem.of(Material.COMMAND_BLOCK, Component.text(ctx.nameOf(section), NamedTextColor.WHITE),
                        List.of(text("gui.hint.open"))), click -> click.open(new SettingsSectionPage(ctx, section)))).toList();
    }

    private static GuiGlass glass(SettingsTopic.Group group) {
        return switch (group) {
            case IMPORTANT -> GuiGlass.LIME;
            case TEAM -> GuiGlass.LIGHT_BLUE;
            case SERVER -> GuiGlass.ORANGE;
            case EXPERTS -> GuiGlass.GRAY;
        };
    }
}
