package dev.universaladmin.schedule;

import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import java.time.Duration;
import java.util.List;
import java.util.Optional;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;

/**
 * Something the server can do on its own at a fixed time - one entry of the
 * schedule's "What should happen?" menu, such as a restart or a backup.
 * Registered by the module that does it
 * ({@code ModuleContext#registerTaskKind}); when, how often and on which
 * server it happens is the schedule's business, so are the task's name, the
 * menus, the commands and the audit log.
 *
 * <p>A kind that only runs an action needs little more than its id, its texts,
 * the {@link #permissions permission} of that action and {@link #start}:
 *
 * <pre>{@code
 * public TaskRun start(TaskStart start) {
 *     return TaskRun.of(start.<BackupInput, Backup>run(CREATE, new BackupInput(start.options().text("world")))
 *             .thenApply(result -> TaskOutcome.from(result, backup -> TaskOutcome.done(DONE, backup.name()))));
 * }
 * }</pre>
 *
 * <p>Everything is called on the main thread. Texts are built in the
 * reader's language ({@link dev.universaladmin.localization.LocaleScope}) as
 * everywhere else. Whatever has a {@link TaskOptions} parameter must cope
 * with options that make no sense: they were typed by someone, or stored by
 * another version.
 *
 * <p>The schedule never depends on a kind behaving well. A method that throws
 * or returns {@code null} is written to the server log and gets the answer of
 * its default here - except {@link #permissions}, {@link
 * #permissionsEverywhere}, {@link #check} and {@link #unavailable}, where
 * nobody may plan or run it, and {@link #skip} and {@link #start}, where that
 * run counts as failed.
 *
 * @since 2.4
 */
public interface TaskKind {

    /** Stored with every task of this kind - it can never change, and neither can the names of its options. */
    Key id();

    /** Its name, e.g. "Restart" - plain text. */
    MessageKey name();

    /** One line about it, below the name in the menu. */
    MessageKey description();

    /** Shown in the menu - an item, not something that is only a block, such as water. */
    Material icon();

    // --- What is entered ----------------------------------------------------------

    /** What the form shows for a new task. */
    default TaskOptions usual() {
        return TaskOptions.NONE;
    }

    /**
     * Adds what has to be entered to the form - and a line of explanation,
     * if it needs one. Keys beginning with {@code task_} belong to the
     * schedule.
     *
     * @param values what the inputs show: {@link #usual}, the task's options, or - if the form comes back
     *               because of a mistake - what {@link #read} just returned
     */
    default void form(GuiForm.Builder form, TaskOptions values) {
    }

    /**
     * What was entered, unchecked: {@link #check} says what is wrong with
     * it, and the form comes back with it. A kind with a {@link #form} has
     * to have this as well, or nothing that was entered is kept.
     */
    default TaskOptions read(GuiForm.Response response) {
        return TaskOptions.NONE;
    }

    /** Why a task cannot have these options, or empty if it can. */
    default Optional<ValidationError> check(TaskOptions options) {
        return Optional.empty();
    }

    // --- What people read -----------------------------------------------------------

    /** What such a task does, in one line of plain text without colours: "Restart, with warnings 15 min and 1 min before". */
    String summary(TaskOptions options);

    /** More lines for the task's page, e.g. the texts of an announcement. */
    default List<Component> details(TaskOptions options) {
        return List.of();
    }

    // --- Rules ------------------------------------------------------------------------

    /**
     * What staff needs, besides the right to manage the schedule, to create,
     * change, switch on, postpone or start such a task: the permissions of
     * what it does. Otherwise the schedule would be a way around them -
     * {@link TaskStart#run} asks for none. An empty list lets everybody plan
     * it who may manage the schedule.
     *
     * <p>Only staff is asked, at that moment: a task goes on when the one
     * who created it has lost the permission or left.
     */
    List<PermissionNode> permissions(TaskOptions options);

    /**
     * What staff needs in addition for a task that runs on every server of a
     * network - if what it does has a permission of its own for that, like
     * the maintenance of the whole network. Planning for other servers takes
     * a permission of the schedule in any case.
     */
    default List<PermissionNode> permissionsEverywhere(TaskOptions options) {
        return List.of();
    }

    /** Why nothing of this kind runs at the moment although it is registered - switched off in a setting, for example. */
    default Optional<MessageKey> unavailable() {
        return Optional.empty();
    }

    /**
     * No plan may repeat it more often than this: one is refused if any two
     * of its runs would be closer together.
     */
    default Duration shortestInterval() {
        return Duration.ZERO;
    }

    /**
     * Harmless and frequent, like an announcement: "Run now" does not ask
     * first, and runs are in the audit log only if the owner wants that
     * ({@code schedule.audit-announcements}).
     */
    default boolean routine() {
        return false;
    }

    /**
     * Whether the server goes down with it, like a restart. Such a run is
     * never made up for, and none is planned for the first five minutes after
     * a start - otherwise a server that comes back at 03:59 would go down
     * again at 04:00.
     */
    default boolean stopsServer() {
        return false;
    }

    // --- Running ------------------------------------------------------------------------

    /**
     * How long before the planned moment {@link #start} is called - for
     * something that is announced or counted down first, the time that
     * takes. The thing itself then happens at the planned moment. At most a
     * day, and less than the time between two runs; what is longer is cut.
     */
    default Duration lead(TaskOptions options) {
        return Duration.ZERO;
    }

    /** A reason to leave out the planned run that is about to start, e.g. a message nobody would read. Runs by hand are not asked. */
    default Optional<TaskOutcome> skip(TaskOptions options) {
        return Optional.empty();
    }

    /**
     * Does it - or begins to: what takes longer goes on in the background and
     * completes {@link TaskRun#outcome} when it is done. Until then no other
     * run of the same task starts; one that would be due is left out. For
     * anything foreseeable return a failed {@link TaskOutcome}, an exception
     * is shown as "unexpected error".
     */
    TaskRun start(TaskStart start);
}
