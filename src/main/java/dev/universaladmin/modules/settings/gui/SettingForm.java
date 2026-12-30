package dev.universaladmin.modules.settings.gui;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingTexts;
import dev.universaladmin.settings.SettingTypes;
import java.util.Optional;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.NamedTextColor;
import org.bukkit.entity.Player;

/**
 * Asks for a setting's value: what it is for, what has to be typed, and a box
 * for "back to the default". The form comes back with what was typed, and
 * says what is wrong with it, until it fits.
 */
final class SettingForm {

    private static final int MAX_LENGTH = 255;

    /** The label of a box never wraps: in a small window there is room for about 60 characters in all. */
    private static final int MAX_DEFAULT_LENGTH = 30;

    private final SettingsGuiContext ctx;
    private final SettingDefinition<?> definition;
    private final String current;
    private final Runnable onCancel;

    /** @param current the value the form starts with, the way it is typed */
    SettingForm(SettingsGuiContext ctx, SettingDefinition<?> definition, String current, Runnable onCancel) {
        this.ctx = ctx;
        this.definition = definition;
        this.current = current;
        this.onCancel = onCancel;
    }

    /** @param onSubmit gets a value that fits, or {@code null} for the default */
    void open(Player viewer, Consumer<String> onSubmit) {
        open(viewer, current, Optional.empty(), onSubmit);
    }

    private void open(Player viewer, String typed, Optional<String> problem, Consumer<String> onSubmit) {
        LocaleScope.run(ctx.messages().localeOf(viewer), () -> {
            String path = definition.key().configPath();
            String standard = SettingsSectionPage.formatDefault(definition);
            GuiForm.Builder form = GuiForm.builder(text("settings.gui.edit.name", SettingTexts.name(ctx.messages(), path)))
                    .message(Component.text(SettingTexts.description(ctx.messages(), definition), NamedTextColor.GRAY));
            problem.ifPresent(wrong -> form.message(Component.text(wrong, NamedTextColor.RED)));
            Component label = text("settings.gui.edit.expected", SettingTexts.expected(ctx.messages(), definition.type()));
            int length = Math.max(MAX_LENGTH, 2 * Math.max(current.length(), typed.length()));
            if (definition.type() == SettingTypes.STRING_LIST) {
                form.multilineText("value", label, typed, length, 6);
            } else {
                form.text("value", label, typed, length);
            }
            if (!current.equals(standard)) {
                form.toggle("reset", text("settings.gui.edit.reset", shortened(SettingTexts.value(ctx.messages(), path, standard))), false);
            }
            form.open(viewer, text("settings.gui.edit.save"), text("gui.cancel"), response -> {
                String value = oneLine(response.text("value"));
                if (response.toggle("reset")) {
                    onSubmit.accept(null);
                    return;
                }
                LocaleScope.run(ctx.messages().localeOf(viewer), () -> {
                    Optional<String> wrong = SettingTexts.problem(ctx.messages(), definition, value);
                    if (wrong.isPresent()) {
                        open(viewer, value, wrong, onSubmit);
                    } else {
                        onSubmit.accept(value);
                    }
                });
            }, onCancel);
        });
    }

    /** The beginning of a long default, a list up to the last entry that fits. The page of the setting shows all of it. */
    static String shortened(String standard) {
        if (standard.length() <= MAX_DEFAULT_LENGTH) {
            return standard;
        }
        int lastEntry = standard.lastIndexOf(", ", MAX_DEFAULT_LENGTH - 5);
        return lastEntry > 0 ? standard.substring(0, lastEntry) + ", ..." : standard.substring(0, MAX_DEFAULT_LENGTH - 3) + "...";
    }

    /** A list may be typed with an entry per line. */
    private String oneLine(String typed) {
        return definition.type() == SettingTypes.STRING_LIST ? typed.trim().replaceAll("\\s*\\n\\s*", ", ") : typed;
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
