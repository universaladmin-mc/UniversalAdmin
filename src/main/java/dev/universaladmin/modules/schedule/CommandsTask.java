package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.CoreTaskKind;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Optional;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.command.CommandException;

/**
 * Console commands, one after the other. As powerful as the console itself,
 * so there are none until the owner allows them in {@code config.yml}.
 */
final class CommandsTask extends CoreTaskKind {

    /** One command per line, with or without a slash. */
    static final String COMMANDS = "commands";
    static final int MAX_COMMANDS = 20;
    private static final int MAX_LENGTH = 8000;

    private final SettingsService settings;
    private final Logger logger;

    CommandsTask(MessageService messages, SettingsService settings, Logger logger) {
        super("commands", Material.COMMAND_BLOCK, "schedule.commands", messages);
        this.settings = settings;
        this.logger = logger;
    }

    @Override
    public void form(GuiForm.Builder form, TaskOptions values) {
        form.message(text("schedule.commands.hint"))
                .multilineText(COMMANDS, text("schedule.commands.field"), values.text(COMMANDS), MAX_LENGTH, 5);
    }

    @Override
    public TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE.with(COMMANDS, response.text(COMMANDS));
    }

    @Override
    public Optional<ValidationError> check(TaskOptions options) {
        int count = commands(options).size();
        return count == 0 ? invalid("schedule.commands.missing")
                : count > MAX_COMMANDS ? invalid("schedule.commands.too-many", String.valueOf(MAX_COMMANDS)) : Optional.empty();
    }

    @Override
    public String summary(TaskOptions options) {
        return plain("schedule.commands.what", String.valueOf(commands(options).size()));
    }

    @Override
    public List<Component> details(TaskOptions options) {
        return preview(commands(options)).stream().map(line -> text("schedule.commands.line", line)).toList();
    }

    @Override
    public List<PermissionNode> permissions(TaskOptions options) {
        return List.of(SchedulePermissions.COMMANDS);
    }

    /** Asked again at every run: switched off in config.yml, existing tasks stop running commands as well. */
    @Override
    public Optional<MessageKey> unavailable() {
        return settings.get(ScheduleSettings.CONSOLE_COMMANDS) ? Optional.empty() : Optional.of(MessageKey.of("schedule.commands.off"));
    }

    @Override
    public TaskRun start(TaskStart start) {
        List<String> commands = commands(start.options());
        TaskOutcome failure = null;
        for (String command : commands) {
            boolean known = false;
            try {
                known = Bukkit.dispatchCommand(Bukkit.getConsoleSender(), command);
            } catch (CommandException e) {
                logger.log(Level.WARNING, e, () -> "The scheduled command \"" + command + "\" failed");
            }
            if (!known && failure == null) {
                failure = TaskOutcome.failed(MessageKey.of("schedule.commands.failed"), command);
            }
        }
        return TaskRun.of(failure != null ? failure : TaskOutcome.done(MessageKey.of("schedule.commands.done"), commands.size()));
    }

    private static List<String> commands(TaskOptions options) {
        return options.lines(COMMANDS).stream().map(line -> line.startsWith("/") ? line.substring(1).trim() : line)
                .filter(line -> !line.isEmpty()).toList();
    }
}
