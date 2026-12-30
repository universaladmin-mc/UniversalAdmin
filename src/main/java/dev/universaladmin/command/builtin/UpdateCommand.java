package dev.universaladmin.command.builtin;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.command.AdminCommand;
import dev.universaladmin.command.CommandInvocation;
import dev.universaladmin.command.CommandMessages;
import dev.universaladmin.command.RemoteConsole;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.update.ApplyUpdateAction;
import dev.universaladmin.update.CheckUpdatesAction;
import dev.universaladmin.update.ShownUpdates;
import dev.universaladmin.update.UpdateApplyResult;
import dev.universaladmin.update.UpdateEntry;
import dev.universaladmin.update.UpdateList;
import dev.universaladmin.update.UpdateTexts;
import java.util.List;
import java.util.logging.Level;

/**
 * {@code /admin update} - shows which of UniversalAdmin and its extensions
 * have a newer release; {@code /admin update confirm [plugin]} downloads what
 * was shown into Bukkit's {@code plugins/update/} folder (see
 * {@link ApplyUpdateAction}), applied by the server itself on the next
 * restart. Never hot-swaps.
 */
public final class UpdateCommand implements AdminCommand {

    private static final String CONFIRM = "confirm";

    private final ShownUpdates shown;
    private final UpdateTexts texts;

    public UpdateCommand(ShownUpdates shown, UpdateTexts texts) {
        this.shown = shown;
        this.texts = texts;
    }

    @Override
    public String name() {
        return "update";
    }

    @Override
    public PermissionNode permission() {
        return CorePermissions.UPDATE_APPLY;
    }

    @Override
    public MessageKey usage() {
        return MessageKey.of("command.update.usage");
    }

    @Override
    public MessageKey description() {
        return MessageKey.of("command.update.description");
    }

    /** After {@code confirm}, what the list this sender saw offers to install. */
    @Override
    public List<String> complete(CommandInvocation invocation) {
        if (invocation.argCount() <= 1) {
            return List.of(CONFIRM);
        }
        return invocation.argCount() == 2 && isConfirm(invocation)
                ? shown.of(invocation.actor()).map(list -> list.installable().stream().map(UpdateEntry::name).toList()).orElse(List.of())
                : List.of();
    }

    private static boolean isConfirm(CommandInvocation invocation) {
        return invocation.arg(0).filter(CONFIRM::equalsIgnoreCase).isPresent();
    }

    @Override
    public void execute(CommandInvocation invocation) {
        if (invocation.argCount() == 0) {
            show(reader(invocation));
        } else if (isConfirm(invocation) && invocation.argCount() <= 2) {
            install(reader(invocation), invocation.arg(1).orElse(null));
        } else {
            invocation.usage(this);
        }
    }

    private static CommandInvocation reader(CommandInvocation invocation) {
        return RemoteConsole.reader(invocation, MessageKey.of("command.update.in-log"));
    }

    private void show(CommandInvocation invocation) {
        invocation.reply("command.update.checking");
        invocation.<Void, UpdateList>run(CheckUpdatesAction.ID, null,
                list -> print(invocation, texts.list(invocation.messages(), list, invocation.player().isPresent())));
    }

    private void install(CommandInvocation invocation, String plugin) {
        invocation.reply("command.update.downloading");
        invocation.<String, List<UpdateApplyResult>>execute(ApplyUpdateAction.ID, plugin)
                .whenComplete((result, error) -> invocation.environment().scheduler().runOnMainThread(() -> {
                    if (error != null) {
                        invocation.environment().logger().log(Level.SEVERE, "Command /" + invocation.label() + " failed unexpectedly", error);
                        invocation.reply(CommandMessages.INTERNAL_ERROR);
                        return;
                    }
                    switch (result) {
                        case ActionResult.Success<List<UpdateApplyResult>> done -> print(invocation, texts.results(
                                invocation.messages(), done.value(), invocation.actor(), invocation.player().isPresent()));
                        case ActionResult.Failure<List<UpdateApplyResult>> refused -> {
                            invocation.reportFailure(refused);
                            if (refused.reason() == FailureReason.CONFLICT) {
                                // Not what they saw, or too long ago: they decide again.
                                show(invocation);
                            }
                        }
                    }
                }));
    }

    private static void print(CommandInvocation invocation, List<String> lines) {
        lines.forEach(line -> invocation.send(ComponentMessages.render(line)));
    }
}
