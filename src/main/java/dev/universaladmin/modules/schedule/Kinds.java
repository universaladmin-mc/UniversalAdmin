package dev.universaladmin.modules.schedule;

import dev.universaladmin.action.ActionResult.FailureReason;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.permission.PermissionNode;
import dev.universaladmin.schedule.TaskKind;
import dev.universaladmin.schedule.TaskKindRegistry;
import dev.universaladmin.schedule.TaskOptions;
import dev.universaladmin.schedule.TaskOutcome;
import dev.universaladmin.schedule.TaskRun;
import dev.universaladmin.schedule.TaskStart;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;
import net.kyori.adventure.text.Component;
import org.bukkit.Material;
import org.bukkit.plugin.java.JavaPlugin;

/**
 * The registered {@link TaskKind}s as the schedule asks them: whatever one of
 * an extension throws or leaves {@code null} is logged once and answered for
 * it, as the API promises, so that it cannot take the list of all tasks, a
 * menu or the clock with it. That means every {@code Throwable}: Kotlin code
 * throws checked exceptions nobody declared, and its {@code TODO()} is an
 * {@code Error}.
 */
public final class Kinds {

    /** Why nobody can plan a kind that cannot say what is needed for it. */
    static final MessageKey BROKEN = MessageKey.of("schedule.kind-broken");

    private final TaskKindRegistry registry;
    private final Logger logger;
    private final Map<Key, Guarded> guarded = new ConcurrentHashMap<>();

    public Kinds(TaskKindRegistry registry, Logger logger) {
        this.registry = registry;
        this.logger = logger;
    }

    /** The same object as long as the same kind is registered, another one after an extension was reloaded. */
    public Optional<TaskKind> get(Key id) {
        Optional<TaskKind> kind = registry.get(id);
        if (kind.isEmpty()) {
            guarded.remove(id); // nothing of an extension that is gone stays in memory
        }
        return kind.map(present -> guard(id, present));
    }

    public List<TaskKind> all() {
        return registry.kinds().stream().map(this::guard).filter(Objects::nonNull).toList();
    }

    /** The kind and whose it is, for the log: whoever reads it has to know which extension to update. */
    static String describe(Key id, TaskKind kind) {
        return kind instanceof Guarded guarded ? id + " of " + guarded.plugin : id.toString();
    }

    /** The plugin the class comes from; without one - in a test - what stands in front of the id. */
    private static String plugin(Key id, TaskKind kind) {
        try {
            return JavaPlugin.getProvidingPlugin(kind.getClass()).getName();
        } catch (Throwable e) {
            return id.namespace();
        }
    }

    private TaskKind guard(TaskKind kind) {
        try {
            return guard(kind.id(), kind);
        } catch (Throwable e) {
            // It had an id when it was registered.
            logger.log(Level.FINE, "A kind of scheduled task does not know its id any more", e);
            return null;
        }
    }

    private TaskKind guard(Key id, TaskKind kind) {
        return guarded.compute(id, (key, known) -> known != null && known.kind == kind ? known : new Guarded(id, kind));
    }

    private final class Guarded implements TaskKind {

        private final Key id;
        private final TaskKind kind;
        private final String plugin;
        /** The questions it failed to answer: the list asks some of them every second. */
        private final Set<String> reported = ConcurrentHashMap.newKeySet();

        private Guarded(Key id, TaskKind kind) {
            this.id = id;
            this.kind = kind;
            this.plugin = plugin(id, kind);
        }

        private <T> T ask(String question, Supplier<T> answer, T otherwise) {
            try {
                T given = answer.get();
                if (given != null) {
                    return given;
                }
                report(question, null);
            } catch (Throwable e) {
                report(question, e);
            }
            return otherwise;
        }

        private void report(String question, Throwable error) {
            if (reported.add(question)) {
                logger.log(Level.WARNING, error, () -> "The kind of scheduled task " + describe(id, this)
                        + (error == null ? " returned null for " : " failed at ") + question);
            }
        }

        @Override
        public Key id() {
            return id;
        }

        @Override
        public MessageKey name() {
            return ask("name", kind::name, MessageKey.of("schedule.kind-nameless"));
        }

        @Override
        public MessageKey description() {
            return ask("description", kind::description, BROKEN);
        }

        @Override
        public Material icon() {
            return ask("icon", () -> item(kind.icon()), Material.PAPER);
        }

        /** Anything else would break the page it is shown on. */
        private static Material item(Material material) {
            boolean item;
            try {
                item = material == null || material.isItem();
            } catch (Throwable e) {
                item = true; // no server to ask
            }
            if (!item) {
                throw new IllegalArgumentException(material + " is not an item");
            }
            return material;
        }

        @Override
        public TaskOptions usual() {
            return ask("usual", kind::usual, TaskOptions.NONE);
        }

        /** Not answered for it, only logged: half a form would overwrite the task with half its options. */
        @Override
        public void form(GuiForm.Builder form, TaskOptions values) {
            try {
                kind.form(form, values);
            } catch (Throwable e) {
                report("form", e);
                throw e;
            }
        }

        /** Like {@link #form}. */
        @Override
        public TaskOptions read(GuiForm.Response response) {
            try {
                return Objects.requireNonNull(kind.read(response), "read() returned null");
            } catch (Throwable e) {
                report("read", e);
                throw e;
            }
        }

        @Override
        public Optional<ValidationError> check(TaskOptions options) {
            return ask("check", () -> kind.check(options), Optional.of(ValidationError.of(FailureReason.CONFLICT, BROKEN)));
        }

        /** {@code null} if it cannot say - the caller has a name for it. */
        @Override
        public String summary(TaskOptions options) {
            return ask("summary", () -> kind.summary(options), null);
        }

        @Override
        public List<Component> details(TaskOptions options) {
            return ask("details", () -> List.copyOf(kind.details(options)), List.of());
        }

        /** {@code null} if it cannot say - then nobody may. */
        @Override
        public List<PermissionNode> permissions(TaskOptions options) {
            return ask("permissions", () -> List.copyOf(kind.permissions(options)), null);
        }

        /** Like {@link #permissions}. */
        @Override
        public List<PermissionNode> permissionsEverywhere(TaskOptions options) {
            return ask("permissionsEverywhere", () -> List.copyOf(kind.permissionsEverywhere(options)), null);
        }

        @Override
        public Optional<MessageKey> unavailable() {
            return ask("unavailable", kind::unavailable, Optional.of(BROKEN));
        }

        @Override
        public Duration shortestInterval() {
            return notNegative(ask("shortestInterval", kind::shortestInterval, Duration.ZERO));
        }

        @Override
        public boolean routine() {
            return ask("routine", kind::routine, false);
        }

        @Override
        public boolean stopsServer() {
            return ask("stopsServer", kind::stopsServer, false);
        }

        @Override
        public Duration lead(TaskOptions options) {
            return notNegative(ask("lead", () -> kind.lead(options), Duration.ZERO));
        }

        @Override
        public Optional<TaskOutcome> skip(TaskOptions options) {
            return ask("skip", () -> kind.skip(options), Optional.of(TaskOutcome.failed(MessageKey.of("schedule.result.error"))));
        }

        @Override
        public TaskRun start(TaskStart start) {
            return Objects.requireNonNull(kind.start(start), "start() returned null");
        }

        private static Duration notNegative(Duration duration) {
            return duration.isNegative() ? Duration.ZERO : duration;
        }
    }
}
