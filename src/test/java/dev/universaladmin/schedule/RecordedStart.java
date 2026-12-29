package dev.universaladmin.schedule;

import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import java.time.Duration;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

/** A run of a task for the tests of a {@link TaskKind}: due at 04:00, and it writes down what the kind asks for. */
public final class RecordedStart implements TaskStart {

    public final List<ActionId> actions = new ArrayList<>();
    public final List<Object> inputs = new ArrayList<>();
    public final List<Duration> staffMessages = new ArrayList<>();
    public final List<TaskOutcome> finished = new ArrayList<>();
    /** What every action answers. */
    public ActionResult<?> answer = ActionResult.success(null);
    public int memory = -1;

    public final List<TaskOutcome> updates = new ArrayList<>();
    public boolean planned = true;

    private final TaskOptions options;
    private final Duration remaining;

    public RecordedStart(TaskOptions options, Duration remaining) {
        this.options = options;
        this.remaining = remaining;
    }

    @Override
    public String taskName() {
        return "Task";
    }

    @Override
    public TaskOptions options() {
        return options;
    }

    @Override
    public Duration remaining() {
        return remaining;
    }

    @Override
    public LocalTime at() {
        return LocalTime.of(4, 0);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <I, R> CompletableFuture<ActionResult<R>> run(ActionId action, I input) {
        actions.add(action);
        inputs.add(input);
        return CompletableFuture.completedFuture((ActionResult<R>) answer);
    }

    @Override
    public boolean planned() {
        return planned;
    }

    @Override
    public void update(TaskOutcome outcome) {
        updates.add(outcome);
    }

    @Override
    public int memory() {
        return memory;
    }

    @Override
    public void remember(int value) {
        memory = value;
    }

    @Override
    public void tellStaff(Duration left) {
        staffMessages.add(left);
    }

    @Override
    public void finished(TaskOutcome outcome) {
        finished.add(outcome);
    }
}
