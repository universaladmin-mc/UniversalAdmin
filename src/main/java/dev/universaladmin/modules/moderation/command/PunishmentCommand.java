package dev.universaladmin.modules.moderation.command;

import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandMessages;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.PlayerTools;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationFormat;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.Punishment;
import dev.universaladmin.modules.moderation.RecentNumbers;
import dev.universaladmin.modules.moderation.WarningNotices;
import dev.universaladmin.modules.moderation.gui.PunishmentDetailPage;
import dev.universaladmin.modules.moderation.punishmentnotes.AddPunishmentNoteAction;
import dev.universaladmin.modules.moderation.punishmentnotes.NoteText;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNote;
import dev.universaladmin.modules.moderation.punishmentnotes.PunishmentNoteRepository;
import dev.universaladmin.modules.moderation.templates.PunishmentTemplate;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.permission.PermissionNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalLong;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/**
 * {@code /admin punishment <number> [note <text>|lift|profile]} - everything
 * about the punishment a player names in their appeal, and what to do about
 * it. The number stays with the punishment (ADR 0040), so the buttons in the
 * chat only carry that and still mean the right player after a rename.
 *
 * <p>The address of an IP ban is not shown: who may see addresses is a
 * matter of its own ({@code universaladmin.players.ip}). Neither are the
 * notes, to somebody on the team whose own punishment it is.
 */
public final class PunishmentCommand extends BaseAdminCommand {

    private static final String NOTE = "note";
    private static final String LIFT = "lift";
    private static final String PROFILE = "profile";

    private static final Pattern NUMBER = Pattern.compile("#?(\\d{1,18})");
    /** So that the rest stays readable; the menu has them all. */
    private static final int NOTES_SHOWN = 10;
    private static final List<PermissionNode> LIFTING = List.of(ModerationPermissions.UNBAN, ModerationPermissions.UNMUTE,
            ModerationPermissions.UNFREEZE, ModerationPermissions.REMOVE_WARN);

    private final ModerationCommands.Dependencies deps;
    private final Optional<PunishmentNoteRepository> notes;
    private final RecentNumbers recent;

    /** @param notes empty if they are off, because there is no table for them */
    public PunishmentCommand(ModerationCommands.Dependencies deps, Optional<PunishmentNoteRepository> notes, RecentNumbers recent) {
        super("punishment", ModerationPermissions.VIEW,
                MessageKey.of("commands.punishment.usage"), MessageKey.of("commands.punishment.description"));
        this.deps = deps;
        this.notes = notes;
        this.recent = recent;
    }

    @Override
    public void execute(CommandInvocation invocation) {
        if (invocation.argCount() < 1) {
            invocation.usage(this);
            return;
        }
        String typed = invocation.args().get(0);
        OptionalLong number = number(typed);
        if (number.isEmpty()) {
            invocation.reply(CommandMessages.INVALID_NUMBER, typed);
            return;
        }
        String text = invocation.joinArgs(2);
        switch (invocation.arg(1).orElse("").toLowerCase(Locale.ROOT)) {
            case "" -> withPunishment(invocation, number.getAsLong(), punishment -> show(invocation, punishment));
            case NOTE -> {
                if (text.isBlank()) {
                    invocation.usage(this);
                    return;
                }
                if (notes.isEmpty()) {
                    invocation.reply("moderation.punishment.notes-off");
                    return;
                }
                withPunishment(invocation, number.getAsLong(), punishment ->
                        invocation.run(AddPunishmentNoteAction.ID, AddPunishmentNoteAction.Input.on(punishment, text)));
            }
            case LIFT -> withPunishment(invocation, number.getAsLong(), punishment -> lift(invocation, punishment));
            case PROFILE -> withPunishment(invocation, number.getAsLong(), punishment -> openProfile(invocation, punishment));
            default -> invocation.usage(this);
        }
    }

    /** With or without the {@code #} it is written with. */
    static OptionalLong number(String typed) {
        var matcher = NUMBER.matcher(typed);
        return matcher.matches() ? OptionalLong.of(Long.parseLong(matcher.group(1))) : OptionalLong.empty();
    }

    private void withPunishment(CommandInvocation invocation, long number, Consumer<Punishment> then) {
        deps.punishments().findById(number).whenComplete((found, error) -> {
            if (error != null) {
                failed(invocation, number, error);
            } else if (found.isEmpty()) {
                invocation.reply("moderation.punishment.not-found", Long.toString(number));
            } else {
                then.accept(found.get());
            }
        });
    }

    private static void failed(CommandInvocation invocation, long number, Throwable error) {
        invocation.environment().logger().log(Level.SEVERE, "Could not read punishment #" + number, error);
        invocation.reply(CommandMessages.INTERNAL_ERROR);
    }

    private void lift(CommandInvocation invocation, Punishment punishment) {
        PunishmentDetailPage.RevokeAction lift = PunishmentDetailPage.revokeActionFor(punishment);
        if (lift == null) {
            invocation.reply("moderation.punishment.nothing-to-lift", Long.toString(punishment.id()));
            return;
        }
        invocation.run(lift.actionId(), lift.input());
    }

    private void openProfile(CommandInvocation invocation, Punishment punishment) {
        var viewer = invocation.player();
        if (viewer.isEmpty()) {
            invocation.reply(CommandMessages.PLAYER_ONLY);
            return;
        }
        if (punishment.withoutPlayer()) {
            invocation.reply("moderation.punishment.no-profile", Long.toString(punishment.id()));
            return;
        }
        deps.services().get(PlayerTools.class).ifPresentOrElse(
                players -> invocation.environment().scheduler().runOnMainThread(() -> players.openProfile(viewer.get(),
                        new PlayerRef(punishment.targetId(), PlayerNames.shownTo(
                                viewer.get(), punishment.targetId(), punishment.targetLastKnownName())))),
                () -> invocation.reply(CommandMessages.DISABLED));
    }

    private void show(CommandInvocation invocation, Punishment punishment) {
        CompletableFuture<List<PunishmentNote>> written = readsNotes(invocation, punishment)
                ? notes.get().newest(punishment, NOTES_SHOWN + 1) : CompletableFuture.completedFuture(null);
        written.whenComplete((list, error) -> {
            if (error != null) {
                failed(invocation, punishment.id(), error);
                return;
            }
            // Whether a warning was seen is an extra: without it, the rest is still worth reading.
            WarningNotices.receipts(deps.services(), List.of(punishment)).exceptionally(unread -> Map.of()).thenAccept(receipts -> {
                facts(invocation, punishment, receipts.get(punishment.id()));
                if (list != null) {
                    notes(invocation, list);
                }
                if (invocation.player().isPresent()) {
                    buttons(invocation, punishment);
                }
            });
        });
    }

    /** What the team thinks about a colleague's punishment is not for them to read. */
    private boolean readsNotes(CommandInvocation invocation, Punishment punishment) {
        return notes.isPresent() && invocation.hasPermission(ModerationPermissions.NOTES)
                && !punishment.targetId().equals(invocation.actor().playerId());
    }

    /** @param receipt whether the player has seen the warning, {@code null} if that is not known */
    private void facts(CommandInvocation invocation, Punishment punishment, NoticeReceipt receipt) {
        MessageService messages = invocation.messages();
        String seen = WarningNotices.describe(receipt, punishment, "commands.history.seen", messages, deps.settings());
        invocation.line("moderation.punishment.header", ModerationFormat.typeName(punishment, messages), Long.toString(punishment.id()),
                ModerationFormat.targetName(ModerationFormat.asKnown(punishment, invocation.sender(), null),
                        invocation.hasPermission(ModerationPermissions.ADDRESSES), messages),
                MessageService.markup(ModerationCommands.status(messages, punishment) + (seen.isEmpty() ? "" : " " + seen)));
        invocation.line("moderation.punishment.reason", punishment.reason() == null || punishment.reason().isBlank()
                ? messages.get(MessageKey.of("common.none")) : punishment.reason());
        invocation.line("moderation.punishment.by", punishment.actorName() == null ? "CONSOLE" : punishment.actorName(),
                ModerationFormat.instant(punishment.createdAt(), deps.settings()));
        if (punishment.expiresAt() != null) {
            invocation.line("moderation.punishment.until", ModerationFormat.expiry(punishment.expiresAt(), deps.settings(), messages));
        }
        if (punishment.template() != null) {
            invocation.line("moderation.punishment.template", deps.templates().find(punishment.template())
                    .map(PunishmentTemplate::name).orElse(punishment.template()));
        }
        String importedFrom = punishment.metadata().get("imported_from");
        if (importedFrom != null) {
            invocation.line("moderation.punishment.imported", importedFrom);
        }
        if (punishment.revokedAt() != null) {
            invocation.line("moderation.punishment.lifted", ModerationFormat.instant(punishment.revokedAt(), deps.settings()));
        }
    }

    /** @param newest the newest first, one more than is shown if there are more */
    private void notes(CommandInvocation invocation, List<PunishmentNote> newest) {
        if (newest.isEmpty()) {
            invocation.line("moderation.punishment.no-notes");
            return;
        }
        invocation.line("moderation.punishment.notes");
        newest.stream().limit(NOTES_SHOWN).forEach(note -> invocation.line("moderation.punishment.note", note.authorName(),
                ModerationFormat.shortInstant(note.createdAt(), deps.settings()), MessageService.markup(NoteText.markup(note.text()))));
        if (newest.size() > NOTES_SHOWN) {
            invocation.line("moderation.punishment.more-notes");
        }
    }

    private void buttons(CommandInvocation invocation, Punishment punishment) {
        List<String> shown = new ArrayList<>();
        if (deps.services().get(PlayerTools.class).isPresent() && !punishment.withoutPlayer()) {
            shown.add(PROFILE);
        }
        PunishmentDetailPage.RevokeAction lift = PunishmentDetailPage.revokeActionFor(punishment);
        if (lift != null && invocation.hasPermission(lift.permission())) {
            shown.add(LIFT);
        }
        if (readsNotes(invocation, punishment)) {
            shown.add(NOTE);
        }
        if (!shown.isEmpty()) {
            invocation.send(ComponentMessages.render(shown.stream().map(button -> invocation.messages().get(
                    MessageKey.of("moderation.punishment.button." + button), Long.toString(punishment.id()))).collect(Collectors.joining(" "))));
        }
    }

    @Override
    public List<String> complete(CommandInvocation invocation) {
        return switch (invocation.argCount()) {
            case 0, 1 -> recent.newest();
            case 2 -> Stream.of(NOTE, LIFT, PROFILE).filter(what -> may(invocation, what)).toList();
            default -> List.of();
        };
    }

    private boolean may(CommandInvocation invocation, String what) {
        return switch (what) {
            case NOTE -> notes.isPresent() && invocation.hasPermission(ModerationPermissions.NOTES);
            case LIFT -> LIFTING.stream().anyMatch(invocation::hasPermission);
            default -> invocation.player().isPresent();
        };
    }
}
