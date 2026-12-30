package dev.universaladmin.modules.moderation.gui;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.core.time.DurationParseException;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.gui.AndMore;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.Durations;
import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.moderation.IpBanReach;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationSettings;
import dev.universaladmin.modules.moderation.ReasonPresets;
import dev.universaladmin.modules.moderation.action.BanInput;
import dev.universaladmin.modules.moderation.action.FreezeInput;
import dev.universaladmin.modules.moderation.action.IpBanInput;
import dev.universaladmin.modules.moderation.action.KickInput;
import dev.universaladmin.modules.moderation.action.MuteInput;
import dev.universaladmin.modules.moderation.action.WarnInput;
import dev.universaladmin.status.MuteKind;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.entity.Player;

/**
 * Punishing one player: reason, duration and - with a voice chat connected -
 * where a mute applies, all in one form (ADR 0023). The form is a question
 * already, so sending it punishes; only a ban asks once more, and its button
 * says what will happen (ADR 0037). Nothing is chosen beforehand: whoever
 * just sends it gets it back with a word about what is missing.
 */
final class PunishForm {

    /** The {@code punishments.reason} column holds 1024; a form keeps it to what fits in a chat line or two. */
    private static final int MAX_REASON_LENGTH = 255;
    private static final int MAX_DURATION_LENGTH = 32;

    private final ModerationGuiContext ctx;
    private final Player viewer;
    private final PlayerRef target;
    private final PunishKind kind;
    private final Runnable back;
    private final List<String> reasons;
    private final List<String> durations;
    private final boolean forEver;

    private PunishForm(ModerationGuiContext ctx, Player viewer, PlayerRef target, PunishKind kind, Runnable back) {
        this.ctx = ctx;
        this.viewer = viewer;
        this.target = target;
        this.kind = kind;
        this.back = back;
        this.reasons = ReasonPresets.offered(ctx.settings(), ctx.messages());
        this.forEver = kind.mayForEver(viewer);
        this.durations = kind.mayForAWhile(viewer) ? durations(ctx.settings().get(ModerationSettings.DURATION_PRESETS), forEver) : List.of();
    }

    /** @param back where a cancelled form and a done punishment lead - usually the page it was opened from */
    static void open(ModerationGuiContext ctx, Player viewer, PlayerRef target, PunishKind kind, Runnable back) {
        LocaleScope.run(ctx.messages().localeOf(viewer),
                () -> new PunishForm(ctx, viewer, target, kind, back).ask(GuiForm.Response.of(Map.of()), null));
    }

    /** The configured durations with an end, then - for whoever may - the one without. */
    static List<String> durations(List<String> presets, boolean forEver) {
        List<String> offered = new ArrayList<>(ModerationFormat.temporary(presets));
        if (forEver) {
            offered.add(PunishAnswer.FOR_EVER);
        }
        return offered;
    }

    /** @param typed what was filled in before, if the form comes back because of {@code problem} */
    private void ask(GuiForm.Response typed, Component problem) {
        GuiForm.Builder form = GuiForm.builder(text("moderation.gui.form." + kind.key() + ".title", target.name()));
        if (problem != null) {
            form.message(problem);
        }
        if (kind == PunishKind.IP_BAN) {
            form.message(text("moderation.gui.form.ipban.about"));
        }
        if (!reasons.isEmpty()) {
            form.choice(PunishAnswer.REASON, text("moderation.gui.form.reason"), options(reasons.stream().<Component>map(Component::text).toList()),
                    typed.choice(PunishAnswer.REASON));
        }
        form.text(PunishAnswer.OWN_REASON, text(reasons.isEmpty() ? "moderation.gui.form.reason" : "moderation.gui.form.own-reason"),
                typed.text(PunishAnswer.OWN_REASON), MAX_REASON_LENGTH);
        if (!durations.isEmpty()) {
            form.choice(PunishAnswer.DURATION, text("moderation.gui.form.duration"),
                    options(durations.stream().<Component>map(preset -> Component.text(writtenOut(preset))).toList()), typed.choice(PunishAnswer.DURATION));
            form.text(PunishAnswer.OWN_DURATION, text("moderation.gui.form.own-duration"), typed.text(PunishAnswer.OWN_DURATION), MAX_DURATION_LENGTH);
        } else if (kind.hasDuration()) {
            form.message(text("moderation.gui.form.only-for-ever"));
        }
        if (kind == PunishKind.MUTE && ctx.voiceChat().isPresent()) {
            form.choice(PunishAnswer.KIND, text("moderation.gui.form.kind"), List.of(
                    new GuiForm.Option(MuteKind.FULL.name(), text("moderation.gui.form.kind-full")),
                    new GuiForm.Option(MuteKind.CHAT.name(), text("moderation.gui.form.kind-chat")),
                    new GuiForm.Option(MuteKind.VOICE.name(), text("moderation.gui.form.kind-voice"))), typed.choice(PunishAnswer.KIND));
        }
        form.open(viewer, text("moderation.gui.form." + kind.key() + ".submit"), text("gui.cancel"), this::answered, back);
    }

    private void answered(GuiForm.Response response) {
        PunishAnswer.Read read = PunishAnswer.read(response, reasons, durations, forEver);
        if (read.problem() != null) {
            ask(response, text(read.problem().value(), read.args().toArray()));
        } else if (kind.asksAgain()) {
            Consumer<IpBanReach.Reach> next = GuiActions.ifStillThere(viewer, reach -> confirm(read.answer(), reach));
            if (kind == PunishKind.IP_BAN) {
                String locale = LocaleScope.current();
                ctx.ipBanReach().of(target, viewer).thenAccept(reach ->
                        ctx.scheduler().runOnMainThread(() -> LocaleScope.run(locale, () -> next.accept(reach))));
            } else {
                next.accept(IpBanReach.Reach.UNKNOWN);
            }
        } else {
            punish(read.answer());
        }
    }

    private void confirm(PunishAnswer answer, IpBanReach.Reach reach) {
        String lasts = answer.lasts() == null ? null : Durations.written(ctx.messages(), answer.lasts());
        String keys = "moderation.gui.form." + kind.key();
        ConfirmationDialog.Builder question = ConfirmationDialog.ask(text(keys + ".question", target.name()))
                .icon(kind.material())
                .danger(ConfirmationDialog.DangerLevel.DANGEROUS)
                .line(text("moderation.gui.form.confirm-reason", answer.reason()))
                .line(lasts == null ? text("moderation.gui.form.confirm-for-ever")
                        : text("moderation.gui.form.confirm-duration", lasts, Dates.dateTime(ctx.messages(), Instant.now().plus(answer.lasts()))))
                .confirmLabel(lasts == null ? text(keys + ".confirm-for-ever") : text(keys + ".confirm", lasts))
                .onCancel(click -> back.run());
        if (!reach.others().isEmpty()) {
            question.line(reach.named() ? text("moderation.gui.form.ipban.others", AndMore.names(ctx.messages(), reach.others()))
                    : text("moderation.gui.form.ipban.others-count", reach.others().size()));
        }
        if (reach.viewer()) {
            question.line(text("moderation.gui.form.ipban.you"));
        }
        Question.ask(viewer, ctx.framework(), ctx.messages(), ctx.settings(), question, () -> punish(answer));
    }

    private void punish(PunishAnswer answer) {
        // From now on, not from when the form was filled in.
        Instant expiresAt = answer.lasts() == null ? null : Instant.now().plus(answer.lasts());
        ActionId action = kind.action(expiresAt == null);
        Object input = switch (kind) {
            case WARN -> new WarnInput(target.id(), answer.reason());
            case MUTE -> new MuteInput(target.id(), answer.reason(), expiresAt, null, answer.muteKind());
            case KICK -> new KickInput(target.id(), answer.reason());
            case FREEZE -> new FreezeInput(target.id(), answer.reason());
            case BAN -> new BanInput(target.id(), answer.reason(), expiresAt);
            case IP_BAN -> new IpBanInput(target.id(), answer.reason(), expiresAt);
        };
        ModerationGuiActions.runAction(ctx, viewer, target, action, input, back);
    }

    /** "Please choose", then one option per entry, identified by its position. */
    private List<GuiForm.Option> options(List<Component> labels) {
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(PunishAnswer.NOTHING_CHOSEN, text("moderation.gui.form.please-choose")));
        for (int i = 0; i < labels.size(); i++) {
            options.add(new GuiForm.Option(Integer.toString(i), labels.get(i)));
        }
        return options;
    }

    /** "7 days" for {@code 7d}; a typo in {@code config.yml} as it is, the form tells whoever chooses it. */
    private String writtenOut(String preset) {
        try {
            return DurationParser.parse(preset).map(duration -> Durations.written(ctx.messages(), duration))
                    .orElseGet(() -> ctx.messages().get(MessageKey.of("moderation.gui.permanent")));
        } catch (DurationParseException e) {
            return preset;
        }
    }

    private Component text(String key, Object... args) {
        return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
    }
}
