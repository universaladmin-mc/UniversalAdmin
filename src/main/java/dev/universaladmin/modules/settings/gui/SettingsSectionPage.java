package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.gui.AbstractListGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiClickType;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLore;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.Question;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.modules.settings.SettingsPermissions;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SetSettingAction;
import dev.universaladmin.settings.SettingChange;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingTexts;
import dev.universaladmin.settings.SettingTypes;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * The settings of one {@link SettingsTopic}, or of one extension. A click
 * changes: on/off switches, a setting with a few values offers them,
 * everything else asks in a form, where it can also be put back to its
 * default - as a right click does everywhere. What needs a restart shows the
 * value that was chosen and says that it is not in use yet. Every change runs
 * through {@link SetSettingAction}, so it is validated, saved to
 * {@code config.yml} (comments kept) and audited. Sensitive settings are
 * shown masked and can only be changed in the file.
 */
final class SettingsSectionPage extends AbstractListGuiPage<SettingDefinition<?>> {

    private static final GuiPageId ID = GuiPageId.core("settings.section");
    /** Longer values are in the lines below: a name is one line that does not wrap. */
    private static final int VALUE_IN_NAME = 24;

    private final SettingsGuiContext ctx;
    /** {@code null} for the section of an extension. */
    private final SettingsTopic topic;
    private final String section;

    SettingsSectionPage(SettingsGuiContext ctx, SettingsTopic topic) {
        this(ctx, topic, topic.id());
    }

    /** @param section the first part of the paths of an extension's settings */
    SettingsSectionPage(SettingsGuiContext ctx, String section) {
        this(ctx, null, section);
    }

    private SettingsSectionPage(SettingsGuiContext ctx, SettingsTopic topic, String section) {
        super(ID, ctx.framework(), ctx.messages(), ctx.scheduler());
        this.ctx = ctx;
        this.topic = topic;
        this.section = section;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, SettingsPermissions.MANAGE);
    }

    @Override
    protected Component title(Player viewer) {
        return topic == null ? text("settings.gui.section.title", ctx.nameOf(section)) : text("settings.topic." + topic.id() + ".name");
    }

    @Override
    protected CompletableFuture<List<SettingDefinition<?>>> loadItems(Player viewer) {
        return CompletableFuture.completedFuture(topic == null
                ? SettingsTopic.others(ctx.offered()).getOrDefault(section, List.of())
                : SettingsTopic.sorted(ctx.offered()).getOrDefault(topic, List.of()));
    }

    @Override
    protected GuiItem render(SettingDefinition<?> definition) {
        String path = definition.key().configPath();
        String chosen = chosen(definition);
        String value = SettingTexts.value(messages, path, chosen);
        List<Component> lore = new ArrayList<>(GuiLore.wrap(
                Component.text(SettingTexts.description(messages, definition), NamedTextColor.GRAY)));
        lore.add(Component.empty());
        if (!isBoolean(definition) && value.length() > VALUE_IN_NAME) {
            lore.addAll(wrapped("settings.gui.section.value", value));
        }
        if (!definition.sensitive() && !Objects.equals(chosen, formatDefault(definition))) {
            lore.addAll(wrapped("settings.gui.section.default", SettingTexts.value(messages, path, formatDefault(definition))));
        }
        if (!chosen.equals(ctx.settings().display(definition))) {
            lore.addAll(wrapped("settings.gui.section.waiting", SettingTexts.value(messages, path, ctx.settings().display(definition))));
        } else if (definition.requiresRestart() && !fixed(definition)) {
            lore.add(text("settings.gui.section.restart"));
        }
        if (!fixed(definition)) {
            lore.add(text(hint(definition)));
        }
        // Where it is in config.yml, for those who edit the file.
        lore.add(Component.text(path, NamedTextColor.DARK_GRAY));

        Component name = text("settings.gui.section.name", SettingTexts.name(messages, path));
        if (isBoolean(definition)) {
            return GuiSwitch.item(messages, Boolean.parseBoolean(chosen), name, lore);
        }
        return GuiItem.of(iconFor(definition), value.length() > VALUE_IN_NAME ? name
                : text("settings.gui.section.name-value", SettingTexts.name(messages, path), value), lore);
    }

    private static String hint(SettingDefinition<?> definition) {
        return definition.sensitive() ? "settings.gui.section.sensitive"
                : isBoolean(definition) ? "settings.gui.section.click-toggle"
                : definition.type().suggestions().isEmpty() && !isLanguage(definition)
                        ? "settings.gui.section.click-edit" : "settings.gui.section.click-choose";
    }

    @Override
    protected void onSelect(GuiClickContext context, SettingDefinition<?> definition) {
        if (definition.sensitive() || fixed(definition)) {
            return;
        }
        Player viewer = context.viewer();
        String path = definition.key().configPath();
        if (context.clickType() == GuiClickType.RIGHT || context.clickType() == GuiClickType.SHIFT_RIGHT) {
            if (!Objects.equals(chosen(definition), formatDefault(definition))) {
                change(viewer, definition, formatDefault(definition), () -> askForReset(viewer, definition));
            }
            return;
        }
        if (isBoolean(definition)) {
            change(viewer, definition, String.valueOf(!Boolean.parseBoolean(chosen(definition))));
            return;
        }
        List<String> options = isLanguage(definition) ? languages() : definition.type().suggestions();
        if (options.isEmpty()) {
            new SettingForm(ctx, definition, chosen(definition), () -> this.open(viewer)).open(viewer, typed -> change(viewer, definition, typed));
            return;
        }
        String chosen = chosen(definition);
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("settings.gui.choose.title", SettingTexts.name(messages, path)), options,
                option -> GuiItem.of(option.equals(chosen) ? Material.LIME_DYE : Material.GRAY_DYE,
                        text("settings.gui.choose.option", SettingTexts.value(messages, path, option)),
                        option.equals(formatDefault(definition)) ? List.of(text("settings.gui.choose.default")) : List.of()).glint(option.equals(chosen)),
                (selectCtx, option) -> change(viewer, definition, option));
    }

    /** What config.yml says - for a setting that needs a restart not the value in use, if it was changed since. */
    private String chosen(SettingDefinition<?> definition) {
        return !definition.requiresRestart() ? ctx.settings().display(definition)
                : ctx.settings().waitingForRestart().stream()
                        .filter(change -> change.definition().key().equals(definition.key()))
                        .map(SettingChange::newValue).findFirst().orElseGet(() -> ctx.settings().display(definition));
    }

    private List<String> languages() {
        return messages.availableLocales().stream().sorted().toList();
    }

    private void change(Player viewer, SettingDefinition<?> definition, String value) {
        change(viewer, definition, value, () -> apply(viewer, definition, value));
    }

    /**
     * Asks first where a click does more than the setting's name says - see {@link SettingWarnings}.
     *
     * @param value          {@code null} for the default
     * @param withoutWarning what happens if there is nothing to warn about
     */
    private void change(Player viewer, SettingDefinition<?> definition, String value, Runnable withoutWarning) {
        String path = definition.key().configPath();
        String next = value == null ? formatDefault(definition) : value;
        Optional<String> warning = next.equals(ctx.settings().display(definition))
                ? Optional.empty() : SettingWarnings.before(messages, path, next);
        if (warning.isEmpty()) {
            withoutWarning.run();
            return;
        }
        boolean off = "false".equals(next);
        ConfirmationDialog.Builder question = ConfirmationDialog
                .ask(off ? text("settings.gui.warning.off", SettingTexts.name(messages, path))
                        : text("settings.gui.warning.change", SettingTexts.name(messages, path), SettingTexts.value(messages, path, next)))
                .icon(iconFor(definition))
                .danger(ConfirmationDialog.DangerLevel.WARNING)
                .line(Component.text(warning.get(), NamedTextColor.GRAY));
        if (definition.requiresRestart()) {
            question.line(text("settings.gui.section.restart"));
        }
        Question.ask(viewer, framework, messages, ctx.settings(), question
                .confirmLabel(text(off ? "settings.gui.warning.confirm-off" : "settings.gui.warning.confirm")),
                () -> apply(viewer, definition, value));
    }

    private void askForReset(Player viewer, SettingDefinition<?> definition) {
        String path = definition.key().configPath();
        Question.ask(viewer, framework, messages, ctx.settings(), ConfirmationDialog.ask(text("settings.gui.reset.title"))
                        .danger(ConfirmationDialog.DangerLevel.WARNING)
                        .confirmLabel(text("settings.gui.reset.confirm"))
                        .line(text("settings.gui.reset.body", SettingTexts.name(messages, path),
                                SettingTexts.value(messages, path, formatDefault(definition)))),
                () -> apply(viewer, definition, null));
    }

    private void apply(Player viewer, SettingDefinition<?> definition, String value) {
        GuiActions.runAndReport(ctx.actionExecutor(), ctx.scheduler(), messages, viewer,
                SetSettingAction.ID, new SetSettingAction.Input(definition.key().configPath(), value), null, () -> this.open(viewer));
    }

    /** Switched off, this menu would be gone, and with it the way back: only config.yml can do that, as the description says. */
    private boolean fixed(SettingDefinition<?> definition) {
        return definition.key().equals(CoreSettings.MODULE_SETTINGS_ENABLED) && Boolean.parseBoolean(chosen(definition));
    }

    private static boolean isBoolean(SettingDefinition<?> definition) {
        return definition.type() == SettingTypes.BOOLEAN;
    }

    private static boolean isLanguage(SettingDefinition<?> definition) {
        return definition.key().equals(CoreSettings.LANGUAGE);
    }

    static <T> String formatDefault(SettingDefinition<T> definition) {
        return definition.type().format(definition.defaultValue());
    }

    private static Material iconFor(SettingDefinition<?> definition) {
        if (definition.sensitive()) {
            return Material.BARRIER;
        }
        if (definition.type() == SettingTypes.BOOLEAN) {
            return Material.LEVER;
        }
        if (definition.type() == SettingTypes.DURATION) {
            return Material.CLOCK;
        }
        if (definition.type() == SettingTypes.STRING_LIST) {
            return Material.BOOK;
        }
        if (definition.type() == SettingTypes.INTEGER || definition.type() == SettingTypes.LONG
                || definition.type() == SettingTypes.DOUBLE) {
            return Material.COMPARATOR;
        }
        if (isLanguage(definition) || !definition.type().suggestions().isEmpty()) {
            return Material.NAME_TAG;
        }
        return Material.PAPER;
    }
}
