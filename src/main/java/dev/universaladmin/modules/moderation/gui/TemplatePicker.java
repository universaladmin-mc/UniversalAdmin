package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.Question;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.action.ModerationActionIds;
import dev.universaladmin.modules.moderation.action.TemplateInput;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplateService;
import dev.universaladmin.modules.moderation.templates.TemplateStep;
import dev.universaladmin.modules.moderation.templates.TemplateTexts;
import java.util.List;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/** Punishing with a template: each one shows the step this player would get, then one question, then it is done. */
final class TemplatePicker {

    private final ModerationGuiContext ctx;
    private final Player viewer;
    private final PlayerRef target;
    private final Runnable back;

    private TemplatePicker(ModerationGuiContext ctx, Player viewer, PlayerRef target, Runnable back) {
        this.ctx = ctx;
        this.viewer = viewer;
        this.target = target;
        this.back = back;
    }

    /** @param back where it goes once the player is punished, or not */
    static void open(ModerationGuiContext ctx, Player viewer, PlayerRef target, Runnable back) {
        TemplatePicker picker = new TemplatePicker(ctx, viewer, target, back);
        String locale = ctx.messages().localeOf(viewer);
        Consumer<List<PunishmentTemplateService.Choice>> next = GuiActions.ifStillThere(viewer, picker::select);
        ctx.templates().preview(target.id()).whenComplete((choices, error) -> ctx.scheduler().runOnMainThread(
                () -> LocaleScope.run(locale, () -> next.accept(error == null ? choices : List.of()))));
    }

    private void select(List<PunishmentTemplateService.Choice> choices) {
        if (choices.isEmpty()) {
            ModerationGuiActions.notifyError(viewer, ctx.messages());
            back.run();
            return;
        }
        SelectionDialog.open(viewer, ctx.framework(), ctx.messages(), ctx.scheduler(),
                text("moderation.gui.moderate.select-template", target.name()), choices,
                choice -> GuiItem.of(material(choice.step()), Component.text(choice.template().name()), List.of(
                        text("moderation.gui.moderate.template-next", TemplateTexts.step(ctx.messages(), choice.step()),
                                choice.stepNumber(), choice.template().steps().size()),
                        text("moderation.gui.form.confirm-reason", choice.template().reason()))),
                (click, choice) -> confirm(choice));
    }

    private void confirm(PunishmentTemplateService.Choice choice) {
        String step = TemplateTexts.step(ctx.messages(), choice.step());
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text("moderation.gui.moderate.template-question", target.name()))
                .icon(material(choice.step()))
                .danger(switch (choice.step().kind()) {
                    case BAN -> ConfirmationDialog.DangerLevel.DANGEROUS;
                    case MUTE, KICK -> ConfirmationDialog.DangerLevel.WARNING;
                    case WARN -> ConfirmationDialog.DangerLevel.NORMAL;
                })
                .line(text("moderation.gui.moderate.confirm-template", choice.template().name(), step,
                        choice.stepNumber(), choice.template().steps().size()))
                .line(text("moderation.gui.form.confirm-reason", choice.template().reason()))
                .confirmLabel(text("moderation.gui.moderate.template-confirm", step))
                .onCancel(click -> back.run());
        Question.ask(viewer, ctx.framework(), ctx.messages(), ctx.settings(), question,
                () -> ModerationGuiActions.runAction(ctx, viewer, target, ModerationActionIds.PUNISH,
                        new TemplateInput(target.id(), choice.template().id(), null), back));
    }

    private static Material material(TemplateStep step) {
        return switch (step.kind()) {
            case WARN -> PunishKind.WARN.material();
            case KICK -> PunishKind.KICK.material();
            case MUTE -> PunishKind.MUTE.material();
            case BAN -> PunishKind.BAN.material();
        };
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
