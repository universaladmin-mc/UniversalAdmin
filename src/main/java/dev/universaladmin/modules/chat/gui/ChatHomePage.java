package dev.universaladmin.modules.chat.gui;

import dev.universaladmin.action.ActionExecutor;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.command.Arguments;
import dev.universaladmin.core.time.DurationParser;
import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiFramework;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRegistry;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiSwitch;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.Question;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.ChatPermissions;
import dev.universaladmin.modules.chat.ChatService;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.modules.chat.protection.ProtectionPermissions;
import dev.universaladmin.modules.chat.protection.ProtectionSettings;
import dev.universaladmin.modules.chat.protection.gui.ProtectionPage;
import dev.universaladmin.modules.chat.protection.gui.ViolationListPage;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.entity.Player;

/**
 * {@code /admin} → Chat: lock/unlock the chat, slow mode, clear the chat,
 * switch your own staff chat on or off, and the way to the chat protection -
 * for a viewer who may only see its violations, straight to those.
 * Every button runs a {@link ChatActions} action.
 */
public final class ChatHomePage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("chat.home");

    private static final int PROTECTION_SLOT = 33;
    private static final List<Duration> SLOW_PRESETS = List.of(
            Duration.ZERO, Duration.ofSeconds(3), Duration.ofSeconds(5), Duration.ofSeconds(10), Duration.ofSeconds(30), Duration.ofMinutes(1));

    private final ChatService chat;
    private final ActionExecutor actions;
    private final TaskScheduler scheduler;
    private final SettingsService settings;
    private final GuiRegistry pages;

    public ChatHomePage(GuiFramework framework, MessageService messages, ChatService chat, ActionExecutor actions, TaskScheduler scheduler,
            SettingsService settings, GuiRegistry pages) {
        super(ID, framework, messages);
        this.chat = chat;
        this.actions = actions;
        this.scheduler = scheduler;
        this.settings = settings;
        this.pages = pages;
    }

    @Override
    protected boolean mayOpen(Player viewer) {
        return hasOneOf(viewer, ChatPermissions.MANAGE, ChatPermissions.STAFF_CHAT,
                ProtectionPermissions.VIEW, ProtectionPermissions.MANAGE, ProtectionPermissions.VIOLATIONS);
    }

    @Override
    protected Component title(Player viewer) {
        return text("chat.gui.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        boolean locked = chat.locked();
        view.place(20, new GuiButton(GuiItem.of(locked ? Material.IRON_DOOR : Material.OAK_DOOR,
                        text(locked ? "chat.gui.locked" : "chat.gui.open"),
                        List.of(text(locked ? "chat.gui.lock-status-locked" : "chat.gui.lock-status-open"),
                                text(locked ? "chat.gui.click-unlock" : "chat.gui.click-lock"))).glint(locked),
                ChatPermissions.MANAGE,
                ctx -> run(ctx.viewer(), locked ? ChatActions.UNLOCK : ChatActions.LOCK, null)), viewer);

        Duration slow = chat.slowMode();
        view.place(22, new GuiButton(GuiItem.of(Material.COBWEB, text("chat.gui.slowmode-now", MessageService.markup(slowMode(slow))),
                        List.of(text("chat.gui.slowmode-lore"), text("gui.hint.change"))).glint(!slow.isZero()),
                ChatPermissions.MANAGE, ctx -> askSlowMode(ctx.viewer(), slow)), viewer);

        view.place(24, new GuiButton(GuiItem.of(Material.LAVA_BUCKET, text("chat.gui.clear"), wrapped("chat.gui.clear-hint")),
                ChatPermissions.MANAGE,
                ctx -> Question.ask(ctx.viewer(), framework, messages, settings, ConfirmationDialog.ask(text("chat.gui.clear"))
                                .icon(Material.LAVA_BUCKET).danger(ConfirmationDialog.DangerLevel.WARNING)
                                .line(text("chat.gui.clear-confirm")).confirmLabel(text("chat.gui.clear")),
                        () -> run(ctx.viewer(), ChatActions.CLEAR, null))), viewer);

        boolean staffChat = chat.staffChatToggled(viewer.getUniqueId());
        List<Component> staffLore = new ArrayList<>(wrapped(staffChat ? "chat.gui.staffchat-on" : "chat.gui.staffchat-off"));
        staffLore.add(text(staffChat ? "gui.hint.switch-off" : "gui.hint.switch-on"));
        view.place(31, new GuiButton(GuiSwitch.item(messages, staffChat, text("chat.gui.staffchat"), staffLore),
                ChatPermissions.STAFF_CHAT, ctx -> run(ctx.viewer(), ChatActions.STAFF_TOGGLE, null)), viewer);

        if (viewer.hasPermission(ProtectionPermissions.VIEW.value()) || viewer.hasPermission(ProtectionPermissions.MANAGE.value())) {
            view.place(PROTECTION_SLOT, protection(), viewer);
        } else {
            view.place(PROTECTION_SLOT, new GuiButton(GuiItem.of(Material.BELL, text("chat.protection.gui.violations"),
                            List.of(text("chat.protection.gui.violations-hint"), text("gui.hint.open"))),
                    ProtectionPermissions.VIOLATIONS, ctx -> pages.get(ViolationListPage.ID).ifPresent(ctx::open)), viewer);
        }
    }

    private GuiButton protection() {
        boolean checked = settings.get(ProtectionSettings.ENABLED);
        List<Component> lore = new ArrayList<>(wrapped(checked ? "chat.gui.protection-hint" : "chat.gui.protection-off-does"));
        if (!checked) {
            lore.addAll(wrapped("chat.gui.protection-off-mild"));
        }
        lore.add(text("gui.hint.open"));
        return GuiButton.of(GuiSwitch.item(messages, Material.SHIELD, checked, text("chat.gui.protection"), lore),
                ctx -> pages.get(ProtectionPage.ID).ifPresent(ctx::open));
    }

    private String slowMode(Duration delay) {
        return delay.isZero() ? messages.get(MessageKey.of("chat.slowmode-none")) : DurationParser.format(delay);
    }

    /** The usual steps to choose from, or a time of one's own - in one form (ADR 0023). */
    private void askSlowMode(Player viewer, Duration current) {
        boolean usual = SLOW_PRESETS.contains(current);
        GuiForm.builder(text("chat.gui.slowmode"))
                .choice("delay", text("chat.gui.slowmode-every"), SLOW_PRESETS.stream()
                        .map(preset -> new GuiForm.Option(Long.toString(preset.toSeconds()), preset.isZero() ? text("chat.gui.slowmode-off")
                                : text("chat.gui.slowmode-step", preset.toSeconds()))).toList(), Long.toString(usual ? current.toSeconds() : 0))
                .text("own", text("chat.gui.slowmode-prompt"), usual ? "" : DurationParser.format(current), 10)
                .open(viewer, text("gui.save"), text("gui.cancel"),
                        response -> {
                            String typed = response.text("own").trim();
                            Optional<Duration> delay = typed.isEmpty()
                                    ? Optional.of(Duration.ofSeconds(Long.parseLong(response.choice("delay")))) : delay(typed);
                            if (delay.isEmpty()) {
                                viewer.sendMessage(text("command.error.invalid-duration", typed));
                                this.open(viewer);
                            } else {
                                run(viewer, ChatActions.SLOW_MODE, delay.get());
                            }
                        }, () -> this.open(viewer));
    }

    private static Optional<Duration> delay(String typed) {
        return typed.equalsIgnoreCase("off") || typed.equals("0") ? Optional.of(Duration.ZERO) : Arguments.duration(typed);
    }

    /** Lock/unlock/slow mode announce themselves to everyone; clear and staff chat report what they did. */
    private <I> void run(Player viewer, ActionId id, I input) {
        GuiActions.runAndReport(actions, scheduler, messages, viewer, id, input, null, () -> this.open(viewer));
    }
}
