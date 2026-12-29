package dev.universaladmin.modules.server.task;

import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.modules.server.ServerPermissions;
import dev.universaladmin.modules.server.action.EnableMaintenanceInput;
import dev.universaladmin.modules.server.action.ServerActionIds;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.util.List;
import org.bukkit.Material;

/** Maintenance mode of this server on or off. */
public final class MaintenanceTask extends CoreTaskKind {

    static final String SWITCH = "switch";
    static final String KICK = "kick";
    static final String REASON = "reason";
    private static final String OFF = "off";

    public MaintenanceTask(MessageService messages) {
        super("maintenance", Material.IRON_DOOR, "server.task.maintenance", messages);
    }

    @Override
    public TaskOptions usual() {
        return TaskOptions.NONE.with(KICK, true);
    }

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text("server.task.maintenance.hint"))
                .message(text("server.task.maintenance.hint-restart"))
                .choice(SWITCH, text("server.task.maintenance.switch"),
                        choices("server.task.maintenance.switches", "on", OFF), values.text(SWITCH))
                .toggle(KICK, text("server.task.maintenance.kick"), values.flag(KICK))
                .text(REASON, text("server.task.maintenance.reason"), values.text(REASON), 200);
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE.with(SWITCH, response.choice(SWITCH)).with(KICK, response.toggle(KICK)).with(REASON, response.textOrNull(REASON));
    }

    @Override
    public String summary(TaskOptions options) {
        return plain(off(options) ? "server.task.maintenance.what-off"
                : options.flag(KICK) ? "server.task.maintenance.what-on-kick" : "server.task.maintenance.what-on");
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(ServerPermissions.MAINTENANCE);
    }

    /** On every server it is the maintenance of the network. */
    @Override
    public List<PermissionNode> permissionsEverywhere(TaskOptions options) {
        return List.of(ServerPermissions.MAINTENANCE_NETWORK);
    }

    @Override
    public TaskRun start(TaskStart start) {
        TaskOptions options = start.options();
        if (off(options)) {
            return TaskRun.of(start.run(ServerActionIds.MAINTENANCE_DISABLE, null)
                    .thenApply(result -> TaskOutcome.from(result, done -> TaskOutcome.done(MessageKey.of("server.task.maintenance.off")))));
        }
        String reason = options.text(REASON).isEmpty() ? null : options.text(REASON);
        return TaskRun.of(start.run(ServerActionIds.MAINTENANCE_ENABLE, new EnableMaintenanceInput(reason, null, options.flag(KICK)))
                .thenApply(result -> TaskOutcome.from(result, done -> TaskOutcome.done(MessageKey.of("server.task.maintenance.on")))));
    }

    private static boolean off(TaskOptions options) {
        return options.text(SWITCH).equals(OFF);
    }
}
