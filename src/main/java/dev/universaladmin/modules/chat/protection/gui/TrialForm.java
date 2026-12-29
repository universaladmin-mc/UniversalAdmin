package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.modules.chat.protection.TextTrial;
import java.util.List;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.JoinConfiguration;
import org.bukkit.entity.Player;

/** "Try a text": the answer comes in the same form, above the text, so that the next one is a word away. */
final class TrialForm {

    /** As long as a chat message can be. */
    private static final int MAX_LENGTH = 256;

    private final ProtectionGuiContext ctx;
    private final Player viewer;
    private final Runnable back;

    TrialForm(ProtectionGuiContext ctx, Player viewer, Runnable back) {
        this.ctx = ctx;
        this.viewer = viewer;
        this.back = back;
    }

    void open() {
        ask("", text("chat.protection.form.try-help"));
    }

    private void ask(String typed, Component above) {
        GuiForm.builder(text("chat.protection.gui.try"))
                .message(above)
                .text("text", text("chat.protection.form.try-text"), typed, MAX_LENGTH)
                .open(viewer, text("chat.protection.form.try-submit"), text("gui.back"), response -> {
                    String text = response.textOrNull("text");
                    if (text == null) {
                        open();
                    } else if (viewer.hasPermission(ProtectionPermissions.VIEW.value())) {
                        ask(text, answer(ctx.trial().of(text)));
                    }
                }, back);
    }

    private Component answer(List<TextTrial.Line> lines) {
        return Component.join(JoinConfiguration.newlines(),
                lines.stream().map(line -> text(line.key(), line.args().toArray())).toList());
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
