package dev.universaladmin.modules.moderation.notes;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.command.BaseAdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.core.PlayerNames;
import dev.universaladmin.core.PlayerRef;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiClickContext;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.PlayerMenuEntry;
import dev.universaladmin.gui.PlayerMenuGroup;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.Dates;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.moderation.ModerationAlerts;
import dev.universaladmin.modules.moderation.ModerationPermissions;
import dev.universaladmin.modules.moderation.ModerationSettings;
import dev.universaladmin.notification.Notification;
import dev.universaladmin.notification.NotificationService;
import dev.universaladmin.notification.StaffAlerts;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.function.Supplier;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;
import org.bukkit.event.EventHandler;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerJoinEvent;

/**
 * The frontends of staff notes: the "Notes" profile button, the
 * {@code /admin notes} command and the "player with notes joined" alert.
 */
public final class NotesSupport {

    /** Everything the notes frontends need. */
    public record Context(
            GuiFramework framework, MessageService messages, TaskScheduler scheduler, ActionExecutor actions,
            PlayerNoteRepository notes, NoteAccess access, SettingsService settings, NotificationService notifications,
            StaffAlerts alerts) {
    }

    private NotesSupport() {
    }

    /** "Notes" on a player's profile. */
    public static PlayerMenuEntry menuEntry(Context ctx) {
        return new PlayerMenuEntry() {
            @Override
            public String id() {
                return "core:moderation.notes";
            }

            @Override
            public PlayerMenuGroup group() {
                return PlayerMenuGroup.VIEW;
            }

            @Override
            public int order() {
                return 20;
            }

            @Override
            public PermissionNode permission() {
                return ModerationPermissions.NOTES;
            }

            /** On their own profile it says why it does nothing, to everybody the same, notes or not. */
            @Override
            public GuiButton button(Player viewer, PlayerRef target) {
                GuiButton button = PlayerMenuEntry.super.button(viewer, target);
                return ctx.access().isRefused(target.id(), viewer.getUniqueId())
                        ? button.unavailable(text("moderation.notes.about-yourself")) : button;
            }

            @Override
            public GuiItem icon(Player viewer, PlayerRef target) {
                return GuiItem.of(Material.WRITABLE_BOOK, text("moderation.notes.gui.button"),
                        List.of(text("moderation.notes.gui.button-lore")));
            }

            @Override
            public CompletableFuture<Supplier<GuiItem>> detailedIcon(Player viewer, PlayerRef target) {
                if (ctx.access().isRefused(target.id(), viewer.getUniqueId())) {
                    return null;
                }
                return ctx.notes().countByTarget(target.id()).thenApply(count -> () -> GuiItem.of(Material.WRITABLE_BOOK,
                        text("moderation.notes.gui.button-count", count), List.of(text("moderation.notes.gui.button-lore")))
                        .amount(count).glint(count > 0));
            }

            @Override
            public void onClick(GuiClickContext context, PlayerRef target) {
                context.open(new NotesPage(ctx.framework(), ctx.messages(), ctx.scheduler(), ctx.notes(), ctx.access(), ctx.actions(),
                        target));
            }

            private Component text(String key, Object... args) {
                return ComponentMessages.render(ctx.messages().get(MessageKey.of(key), args));
            }
        };
    }

    /** {@code /admin notes <player> [add <text>|remove <id>]}. */
    public static final class NotesCommand extends BaseAdminCommand {

        private final Context ctx;

        public NotesCommand(Context ctx) {
            super("notes", ModerationPermissions.NOTES, MessageKey.of("commands.notes.usage"), MessageKey.of("commands.notes.description"));
            this.ctx = ctx;
            aliases("note");
        }

        @Override
        public void execute(CommandInvocation invocation) {
            if (invocation.argCount() < 1) {
                invocation.usage(this);
                return;
            }
            if (invocation.args().get(0).equalsIgnoreCase("remove")) {
                if (invocation.argCount() < 2) {
                    invocation.usage(this);
                    return;
                }
                invocation.integer(1).ifPresent(id -> invocation.run(NoteActions.REMOVE, (long) id));
                return;
            }
            invocation.withPlayer(0, player -> {
                if (invocation.argCount() > 2 && invocation.args().get(1).equalsIgnoreCase("add")) {
                    String text = invocation.joinArgs(2);
                    if (text.length() > NoteActions.MAX_LENGTH) {
                        invocation.reply("moderation.notes.too-long", NoteActions.MAX_LENGTH);
                        return;
                    }
                    invocation.run(NoteActions.ADD, new NoteActions.AddInput(player.id(), player.name(), text));
                    return;
                }
                if (invocation.player().filter(staff -> ctx.access().isRefused(player.id(), staff.getUniqueId())).isPresent()) {
                    invocation.reply("moderation.notes.about-yourself");
                    return;
                }
                ctx.notes().findByTarget(player.id(), 20).whenComplete((list, error) -> {
                    if (error != null) {
                        invocation.reply("command.error.internal");
                    } else if (list.isEmpty()) {
                        invocation.reply("moderation.notes.none", player.name());
                    } else {
                        invocation.line("moderation.notes.header", player.name(), list.size());
                        list.forEach(note -> invocation.line("moderation.notes.entry", String.valueOf(note.id()), note.text(),
                                note.authorName(), Dates.dateTime(ctx.messages(), note.createdAt())));
                    }
                });
            });
        }

        @Override
        public List<String> complete(CommandInvocation invocation) {
            if (invocation.argCount() <= 1) {
                List<String> options = new java.util.ArrayList<>(Arguments.visiblePlayerNames(invocation.sender()));
                options.add("remove");
                return options;
            }
            return invocation.argCount() == 2 && !invocation.args().get(0).equalsIgnoreCase("remove") ? List.of("add") : List.of();
        }
    }

    /** Tells staff with notes permission when a player with notes joins - but not that player, if they are staff. */
    public static final class JoinAlertListener implements Listener {

        private final Context ctx;

        public JoinAlertListener(Context ctx) {
            this.ctx = ctx;
        }

        @EventHandler(priority = EventPriority.MONITOR)
        public void onJoin(PlayerJoinEvent event) {
            if (!ctx.settings().get(ModerationSettings.NOTES_JOIN_ALERT)) {
                return;
            }
            Player player = event.getPlayer();
            ctx.notes().countByTarget(player.getUniqueId()).thenAccept(count -> {
                if (count > 0) {
                    String name = PlayerNames.real(player);
                    Notification alert = Notification.personal(reader -> ctx.messages().get(MessageKey.of("moderation.notes.join-alert"),
                            PlayerNames.shownTo(reader, player.getUniqueId(), name), count));
                    // Somebody who comes back vanished comes back unnoticed.
                    ctx.scheduler().runOnMainThread(() -> ctx.alerts().receivers(ModerationAlerts.NOTES).stream()
                            .filter(staff -> staff.canSee(player) && !ctx.access().isRefused(player.getUniqueId(), staff.getUniqueId()))
                            .forEach(staff -> ctx.notifications().notifyPlayer(staff.getUniqueId(), alert)));
                }
            });
        }
    }
}
