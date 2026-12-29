package dev.universaladmin.modules.whitelist.gui;

import dev.universaladmin.gui.AbstractGuiPage;
import dev.universaladmin.gui.ConfirmationDialog;
import dev.universaladmin.gui.GuiActions;
import dev.universaladmin.gui.GuiButton;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.gui.GuiItem;
import dev.universaladmin.gui.GuiLayout;
import dev.universaladmin.gui.GuiPageId;
import dev.universaladmin.gui.GuiRenderContext;
import dev.universaladmin.gui.GuiTextInput;
import dev.universaladmin.gui.GuiView;
import dev.universaladmin.gui.SelectionDialog;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.modules.whitelist.WhitelistPermissions;
import dev.universaladmin.modules.whitelist.WhitelistScope;
import dev.universaladmin.modules.whitelist.WhitelistSettings;
import dev.universaladmin.modules.whitelist.action.AddWhitelistEntryInput;
import dev.universaladmin.modules.whitelist.action.WhitelistActionIds;
import dev.universaladmin.settings.CoreSettings;
import dev.universaladmin.settings.SettingParseException;
import dev.universaladmin.settings.SettingTypes;
import java.time.Instant;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.function.Consumer;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.OfflinePlayer;
import org.bukkit.entity.Player;

/**
 * Add wizard: search offline player -&gt; select -&gt; one form with reason,
 * notes and expiration (all optional) -&gt; confirm -&gt; action. One
 * page with chained private methods, the same "wizard" shape {@code
 * ModeratePlayerPage} establishes - the accumulated data ({@code target},
 * {@code reason}, {@code notes}) is carried purely as method parameters.
 */
public final class WhitelistAddPage extends AbstractGuiPage {

    public static final GuiPageId ID = GuiPageId.core("whitelist.add");

    private final WhitelistGuiContext ctx;
    private final WhitelistScope scope;

    /** @param scope which whitelist the player is added to */
    public WhitelistAddPage(WhitelistGuiContext ctx, WhitelistScope scope) {
        super(ID, ctx.framework(), ctx.messages());
        this.ctx = ctx;
        this.scope = scope;
    }

    @Override
    protected boolean refreshable() {
        return false;
    }

    @Override
    protected Component title(Player viewer) {
        return text(scope == WhitelistScope.NETWORK ? "whitelist.gui.add.network-title" : "whitelist.gui.add.title");
    }

    @Override
    protected void renderContent(GuiRenderContext context) {
        GuiView view = context.view();
        Player viewer = context.viewer();
        view.place(GuiLayout.contentSlot(GuiLayout.contentSize() / 2),
                new GuiButton(GuiItem.of(Material.COMPASS, text("whitelist.gui.add.search")), WhitelistPermissions.ADD,
                        clickCtx -> promptSearch(clickCtx.viewer())),
                viewer);
    }

    private void promptSearch(Player viewer) {
        GuiTextInput.request(viewer, text("whitelist.gui.add.title"), text("whitelist.gui.add.prompt-search"), "",
                text("gui.confirm"), text("gui.cancel"),
                submitted -> {
                    if (submitted == null || submitted.isBlank()) {
                        this.open(viewer);
                        return;
                    }
                    search(viewer, submitted.trim());
                },
                () -> this.open(viewer));
    }

    private void search(Player viewer, String query) {
        // Bukkit.getOfflinePlayers() itself must run on the main thread like
        // any other Bukkit API call (see docs/architecture/threading.md) -
        // this method is already on the main thread (called from
        // GuiTextInput's submit callback), so the snapshot is captured here
        // and only the CPU-only filter/sort/limit below runs off-thread.
        OfflinePlayer[] snapshot = Bukkit.getOfflinePlayers();
        Consumer<List<OfflinePlayer>> next = GuiActions.ifStillThere(viewer, matches -> selectPlayer(viewer, matches));
        ctx.scheduler().supplyAsync(() -> {
            int max = ctx.settings().get(WhitelistSettings.SEARCH_MAX_RESULTS);
            String needle = query.toLowerCase(Locale.ROOT);
            return Arrays.stream(snapshot)
                    .filter(op -> op.getName() != null && op.getName().toLowerCase(Locale.ROOT).contains(needle))
                    .sorted(Comparator.comparing(OfflinePlayer::getName, String.CASE_INSENSITIVE_ORDER))
                    .limit(max)
                    .toList();
        }).thenAccept(matches -> ctx.scheduler().runOnMainThread(() -> next.accept(matches)));
    }

    private void selectPlayer(Player viewer, List<OfflinePlayer> matches) {
        if (matches.isEmpty()) {
            viewer.sendMessage(ComponentMessages.render(messages.get(viewer, MessageKey.of("whitelist.gui.add.no-matches"))));
            this.open(viewer);
            return;
        }
        SelectionDialog.open(viewer, framework, messages, ctx.scheduler(), text("whitelist.gui.add.select-player"), matches,
                op -> GuiItem.playerHead(op, Component.text(op.getName()), List.of()),
                (selectCtx, op) -> promptDetails(viewer, op.getUniqueId(), op.getName()));
    }

    /** Reason, notes and - with the permission for it - an expiry in one form (ADR 0023). */
    private void promptDetails(Player viewer, UUID targetId, String targetName) {
        boolean temporary = viewer.hasPermission(WhitelistPermissions.TEMPORARY.value());
        GuiForm.Builder form = GuiForm.builder(text("whitelist.gui.add.title", targetName))
                .text("reason", text("whitelist.gui.add.prompt-reason"), "", 255)
                .multilineText("notes", text("whitelist.gui.add.prompt-notes"), "", 255, 3);
        if (temporary) {
            form.text("expiration", text("whitelist.gui.add.prompt-expiration"), "", 32);
        }
        form.open(viewer, text("gui.confirm"), text("gui.cancel"), response -> {
            String expiration = temporary ? response.textOrNull("expiration") : null;
            Instant expiresAt = null;
            if (expiration != null) {
                try {
                    expiresAt = Instant.now().plus(SettingTypes.DURATION.parse(expiration));
                } catch (SettingParseException e) {
                    viewer.sendMessage(text("command.error.invalid-duration", expiration));
                    this.open(viewer);
                    return;
                }
            }
            confirmAdd(viewer, targetId, targetName, response.textOrNull("reason"), response.textOrNull("notes"), expiresAt);
        }, () -> this.open(viewer));
    }

    private void confirmAdd(Player viewer, UUID targetId, String targetName, String reason, String notes, Instant expiresAt) {
        AddWhitelistEntryInput input = new AddWhitelistEntryInput(targetId, targetName, reason, notes, expiresAt);
        Runnable apply = () -> WhitelistGuiActions.runAction(ctx, viewer,
                scope == WhitelistScope.NETWORK ? WhitelistActionIds.NETWORK_ADD : WhitelistActionIds.ADD, input,
                () -> new WhitelistMembersListPage(ctx, scope).open(viewer));
        if (!ctx.settings().get(CoreSettings.GUI_CONFIRMATIONS)) {
            apply.run();
            return;
        }
        ConfirmationDialog.open(viewer, framework, messages, text("whitelist.gui.add.title", targetName),
                List.of(text("whitelist.gui.add.confirm", targetName)), ConfirmationDialog.DangerLevel.NORMAL,
                confirmCtx -> apply.run(), confirmCtx -> confirmCtx.back());
    }
}
