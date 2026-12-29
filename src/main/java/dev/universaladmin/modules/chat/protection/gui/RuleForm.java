package dev.universaladmin.modules.chat.protection.gui;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.chat.protection.ProtectionRule;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.ProtectionTexts;
import dev.universaladmin.modules.chat.protection.Reaction;
import dev.universaladmin.punishment.TemplatePunisher;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingValue;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/** The settings of one rule in one form (ADR 0023): limits, reaction, telling staff and automatic punishment. */
final class RuleForm {

    private static final int MAX_ALLOWED_TEXT = 2000;

    private final ProtectionGuiContext ctx;
    private final ProtectionRule rule;
    private final ProtectionSettings.RuleKeys keys;
    private final GuiForm.Builder form;
    /** How to read each setting's new value from the answer, in the order they are asked. */
    private final Map<SettingKey<?>, Function<GuiForm.Response, String>> answers = new LinkedHashMap<>();
    /** What the form showed. What was left at that is not written: somebody else may have changed it since. */
    private final Map<SettingKey<?>, String> shown = new HashMap<>();

    RuleForm(ProtectionGuiContext ctx, ProtectionRule rule) {
        this.ctx = ctx;
        this.rule = rule;
        this.keys = ProtectionSettings.of(rule);
        this.form = GuiForm.builder(text("chat.protection.form.title", ctx.texts().name(rule)));
    }

    void open(Player viewer, Runnable afterwards) {
        form.message(text("chat.protection.rule." + rule.id() + ".explained"));
        limits();
        List<GuiForm.Option> reactions = new ArrayList<>();
        for (Reaction reaction : Reaction.values()) {
            if (reaction != Reaction.REPLACE || rule.canReplace()) {
                reactions.add(new GuiForm.Option(reaction.id(), ComponentMessages.render(ctx.texts().reaction(rule, reaction))));
            }
        }
        form.choice("reaction", text("chat.protection.form.reaction"), reactions, ctx.settings().get(keys.reaction()).id());
        answers.put(keys.reaction(), response -> response.choice("reaction"));
        form.toggle("notify", text("chat.protection.form.notify"), ctx.settings().get(keys.notifyStaff()));
        answers.put(keys.notifyStaff(), response -> Boolean.toString(response.toggle("notify")));
        punishment();
        answers.keySet().forEach(key -> shown.put(key, written(key)));
        form.open(viewer, text("gui.save"), text("gui.cancel"), response -> {
            Map<SettingKey<?>, String> values = new LinkedHashMap<>();
            answers.forEach((key, answer) -> {
                String value = answer.apply(response);
                if (value != null && !value.equals(shown.get(key))) {
                    values.put(key, value);
                }
            });
            ProtectionPage.change(ctx, viewer, ProtectionTexts.nameKey(rule), values, afterwards);
        }, afterwards);
    }

    /** The value the way it is typed. */
    private <T> String written(SettingKey<T> key) {
        SettingValue<T> value = ctx.settings().getValue(key);
        return value.definition().type().format(value.value());
    }

    private void limits() {
        switch (rule) {
            case ADVERTISING -> {
                form.multilineText("allowed", text("chat.protection.form.allowed"),
                        String.join("\n", ctx.settings().get(ProtectionSettings.ALLOWED_ADDRESSES)), MAX_ALLOWED_TEXT, 6);
                answers.put(ProtectionSettings.ALLOWED_ADDRESSES, response -> response.text("allowed").trim().replaceAll("\\s*[\\n,]\\s*", ", "));
            }
            case WORDS -> form.message(text("chat.protection.form.words", ctx.words().entries().size()));
            case FLOOD -> {
                slider(ProtectionSettings.FLOOD_MESSAGES, "messages", 2, 20, 1);
                duration(ProtectionSettings.FLOOD_WITHIN, "within");
            }
            case REPEAT -> {
                slider(ProtectionSettings.REPEAT_TIMES, "times", 1, 10, 1);
                duration(ProtectionSettings.REPEAT_WITHIN, "within");
                slider(ProtectionSettings.REPEAT_SIMILARITY, "similarity", 50, 100, 5);
            }
            case STRETCHED -> slider(ProtectionSettings.STRETCHED_MAX, "stretched", 2, 20, 1);
            case CAPS -> {
                slider(ProtectionSettings.CAPS_PERCENT, "percent", 10, 100, 5);
                slider(ProtectionSettings.CAPS_MIN_LETTERS, "letters", 1, 50, 1);
            }
        }
    }

    private void punishment() {
        List<TemplatePunisher.Template> templates = ctx.violations().templates();
        if (templates.isEmpty()) {
            form.message(text("chat.protection.form.no-templates"));
            return;
        }
        slider(keys.punishAfter(), "punish_after", 0, 20, 1);
        duration(keys.punishWithin(), "punish_within");
        form.choice("punish_template", text("chat.protection.form.punish_template"), templates.stream()
                .map(template -> new GuiForm.Option(template.id(), Component.text(template.name()))).toList(),
                ctx.settings().get(keys.punishTemplate()));
        // Without punishment the template stays as it was - the first one is only preselected.
        answers.put(keys.punishTemplate(), response -> response.number("punish_after") < 1 ? null : response.choice("punish_template"));
    }

    /** A value from config.yml may lie beyond the slider's usual range; it widens for it. */
    private void slider(SettingKey<Integer> key, String name, int min, int max, int step) {
        int current = ctx.settings().get(key);
        form.number(name, text("chat.protection.form." + name), Math.min(min, current), Math.max(max, current), step, current);
        answers.put(key, response -> Integer.toString(Math.round(response.number(name))));
    }

    private void duration(SettingKey<Duration> key, String name) {
        form.text(name, text("chat.protection.form." + name), SettingTypes.DURATION.format(ctx.settings().get(key)), 10);
        answers.put(key, response -> response.textOrNull(name));
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
