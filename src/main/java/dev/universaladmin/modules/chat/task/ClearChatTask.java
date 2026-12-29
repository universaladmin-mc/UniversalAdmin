package dev.universaladmin.modules.chat.task;

import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.chat.ChatPermissions;
import dev.universaladmin.modules.chat.action.ChatActions;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.util.List;
import org.bukkit.Material;

/** Empties the chat at a fixed time - nothing to enter. */
public final class ClearChatTask extends CoreTaskKind {

    public ClearChatTask(MessageService messages) {
        super("clear-chat", Material.PAPER, "chat.task", messages);
    }

    @Override
    public String summary(TaskOptions options) {
        return plain("chat.task.what");
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(ChatPermissions.MANAGE);
    }

    @Override
    public TaskRun start(TaskStart start) {
        return TaskRun.of(start.run(ChatActions.CLEAR, null)
                .thenApply(result -> TaskOutcome.from(result, done -> TaskOutcome.done(MessageKey.of("chat.task.done")))));
    }
}
