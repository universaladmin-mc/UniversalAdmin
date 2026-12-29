package dev.universaladmin.module;

import dev.universaladmin.core.UniversalAdmin;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Drives every registered {@link Module} through {@code DISCOVERED -&gt;
 * LOADED -&gt; ENABLED} (via {@link #loadAll()}/{@link #enableAll()}) and back
 * down to {@code DISABLED} (via {@link #disableAll()}), in dependency order.
 *
 * <p><b>Failure isolation:</b> a module is not a critical core component
 * (see docs/architecture/modules.md for the full critical/non-critical
 * list). If a module's {@code onLoad}/{@code onEnable} throws, its own
 * database migrations fail ({@link #applyMigrations()}), or one of its
 * declared {@link ModuleDescriptor#dependencies()} never reached {@code ENABLED},
 * that module - and only that module - is marked {@link ModuleState#FAILED},
 * with the exception logged in full. Every other module still gets a chance
 * to load/enable. This class never swallows an exception silently; every
 * failure is logged with the offending module id before being isolated.
 *
 * <p>A dependency <i>cycle</i> among modules is different: it means the
 * declared module graph itself is broken, which no amount of isolation can
 * route around, so {@link #loadAll()} throws instead of limping onward.
 */
public final class ModuleManager {

    private final UniversalAdmin platform;
    private final ModuleRegistry registry;
    private final Logger logger;
    private final Map<ModuleId, ModuleContext> contexts = new LinkedHashMap<>();
    private final List<ModuleId> enabledOrder = new ArrayList<>();
    private final Map<ModuleId, ModuleFailure> failures = new ConcurrentHashMap<>();

    public ModuleManager(UniversalAdmin platform) {
        this.platform = platform;
        this.registry = platform.moduleRegistry();
        this.logger = platform.logger();
    }

    /** Registers a module. Must happen before {@link #loadAll()}. */
    public void register(Module module) {
        registry.register(module);
        failures.remove(module.descriptor().id());
        logger.fine(() -> "Discovered module " + module.descriptor().id());
    }

    /** Why every module that is {@link ModuleState#FAILED} did not start. Safe from any thread. */
    public Map<ModuleId, ModuleFailure> failures() {
        return Map.copyOf(failures);
    }

    private void fail(ModuleId id, ModuleFailure failure) {
        failures.put(id, failure);
        registry.transition(id, ModuleState.FAILED);
    }

    /**
     * Runs {@link Module#onLoad} for every {@code DISCOVERED} module, in
     * dependency order. A module whose declared dependency was never
     * registered at all, or whose {@code onLoad} throws, becomes
     * {@link ModuleState#FAILED} and is skipped by {@link #enableAll()}. That
     * includes a {@link LinkageError}: an extension built against another API
     * version, or an API this Paper version does not have.
     *
     * @throws IllegalStateException if the declared module graph contains a dependency cycle
     */
    public void loadAll() {
        for (Module module : topologicalOrder(registry.all())) {
            ModuleId id = module.descriptor().id();
            Set<ModuleId> unknownDependencies = unknownDependencies(module);
            if (!unknownDependencies.isEmpty()) {
                logger.severe(() -> "Module " + id + " depends on unregistered module(s) "
                        + unknownDependencies + " - marking it FAILED.");
                fail(id, ModuleFailure.dependency(unknownDependencies));
                continue;
            }

            ModuleContext context = ModuleContext.of(id, platform);
            contexts.put(id, context);
            try {
                module.onLoad(context);
                registry.transition(id, ModuleState.LOADED);
            } catch (Exception | LinkageError e) {
                logger.log(Level.SEVERE, "Module " + id + " failed to load - marking it FAILED.", e);
                fail(id, ModuleFailure.of(e));
                context.resources().closeAll(logger);
            }
        }
    }

    /**
     * Applies the migrations the modules registered in {@link Module#onLoad} -
     * between {@link #loadAll()} and {@link #enableAll()}, because a module
     * may read its tables as soon as it is enabled. A module whose own
     * migrations ({@link dev.universaladmin.storage.Migration#namespace()})
     * fail becomes {@link ModuleState#FAILED} and is not enabled; one that
     * depends on it fails like with any other failed dependency.
     *
     * @throws IllegalStateException if a migration of the numbering all modules share fails - no module can
     *                               trust the tables then
     */
    public void applyMigrations() {
        platform.storage().migrations().runPendingByOwner().forEach((owner, error) -> {
            ModuleId id = new ModuleId(owner);
            logger.log(Level.SEVERE, "Module " + id + " could not set up its database tables - marking it FAILED. Everything "
                    + "else runs without it; the next start tries again.", error);
            ModuleContext context = contexts.get(id);
            if (context != null && registry.state(id) == ModuleState.LOADED) {
                fail(id, ModuleFailure.of(error));
                context.resources().closeAll(logger);
            }
        });
    }

    /**
     * Runs {@link Module#onEnable} for every {@code LOADED} module, in
     * dependency order, skipping (and marking {@link ModuleState#FAILED}) a
     * module whose dependency is not {@code ENABLED} by the time it's this
     * module's turn.
     */
    public void enableAll() {
        for (Module module : topologicalOrder(registry.withState(ModuleState.LOADED))) {
            ModuleId id = module.descriptor().id();
            Set<ModuleId> unsatisfied = unsatisfiedDependencies(module);
            if (!unsatisfied.isEmpty()) {
                logger.severe(() -> "Module " + id + " cannot enable - dependency/dependencies not enabled: "
                        + unsatisfied);
                fail(id, ModuleFailure.dependency(unsatisfied));
                continue;
            }

            ModuleContext context = contexts.get(id);
            try {
                module.onEnable(context);
                registry.transition(id, ModuleState.ENABLED);
                enabledOrder.add(id);
                logger.info(() -> module.descriptor().displayName() + " module enabled (" + id + ")");
            } catch (Exception | LinkageError e) {
                logger.log(Level.SEVERE, "Module " + id + " failed to enable - marking it FAILED.", e);
                fail(id, ModuleFailure.of(e));
                // Release anything the module managed to register before it threw,
                // so a half-failed enable never leaks a listener or task.
                context.resources().closeAll(logger);
            }
        }
    }

    /**
     * Disables every currently {@code ENABLED} module in reverse enable
     * order and releases its {@link ModuleResources}, regardless of whether
     * {@code onDisable} itself throws.
     */
    public void disableAll() {
        List<ModuleId> reverse = new ArrayList<>(enabledOrder);
        Collections.reverse(reverse);
        for (ModuleId id : reverse) {
            Module module = registry.get(id).orElseThrow();
            ModuleContext context = contexts.get(id);
            try {
                module.onDisable(context);
            } catch (Exception | LinkageError e) {
                logger.log(Level.SEVERE, "Module " + id + " threw while disabling - continuing cleanup.", e);
            } finally {
                context.resources().closeAll(logger);
                registry.transition(id, ModuleState.DISABLED);
            }
        }
        enabledOrder.clear();
        contexts.clear();
    }

    /**
     * Registers, loads and enables one module after startup - how an
     * extension's module joins a running platform. {@code beforeEnable} runs
     * between {@code onLoad} and {@code onEnable} (the caller applies the
     * module's freshly registered migrations there, mirroring the startup
     * order). Failure isolation is the same as for {@link #loadAll}/{@link
     * #enableAll}: a failing module ends up {@code FAILED}, logged, and the
     * rest of the platform is untouched.
     *
     * @return the module's state afterwards - {@code ENABLED} or {@code FAILED}
     */
    public ModuleState loadAndEnable(Module module, Runnable beforeEnable) {
        register(module);
        ModuleId id = module.descriptor().id();
        Set<ModuleId> unsatisfied = unsatisfiedDependencies(module);
        if (!unsatisfied.isEmpty()) {
            logger.severe(() -> "Module " + id + " cannot enable - dependency/dependencies not enabled: " + unsatisfied);
            fail(id, ModuleFailure.dependency(unsatisfied));
            return ModuleState.FAILED;
        }
        ModuleContext context = ModuleContext.of(id, platform);
        contexts.put(id, context);
        try {
            module.onLoad(context);
            registry.transition(id, ModuleState.LOADED);
            beforeEnable.run();
            module.onEnable(context);
            registry.transition(id, ModuleState.ENABLED);
            enabledOrder.add(id);
            logger.info(() -> module.descriptor().displayName() + " module enabled (" + id + ")");
            return ModuleState.ENABLED;
        } catch (Exception | LinkageError e) {
            logger.log(Level.SEVERE, "Module " + id + " failed to start - marking it FAILED.", e);
            fail(id, ModuleFailure.of(e));
            context.resources().closeAll(logger);
            contexts.remove(id);
            return ModuleState.FAILED;
        }
    }

    /**
     * Disables one {@code ENABLED} module (and releases its resources) -
     * used when the plugin that contributed it is disabled. Modules that
     * declared a dependency on it are disabled first. A no-op for a module
     * that is not enabled.
     */
    public void disable(ModuleId id) {
        if (registry.get(id).isEmpty() || registry.state(id) != ModuleState.ENABLED) {
            return;
        }
        for (Module dependent : List.copyOf(registry.withState(ModuleState.ENABLED))) {
            if (dependent.descriptor().dependencies().contains(id)) {
                disable(dependent.descriptor().id());
            }
        }
        Module module = registry.get(id).orElseThrow();
        ModuleContext context = contexts.get(id);
        try {
            module.onDisable(context);
        } catch (Exception | LinkageError e) {
            logger.log(Level.SEVERE, "Module " + id + " threw while disabling - continuing cleanup.", e);
        } finally {
            context.resources().closeAll(logger);
            registry.transition(id, ModuleState.DISABLED);
            enabledOrder.remove(id);
            contexts.remove(id);
        }
        logger.info(() -> module.descriptor().displayName() + " module disabled (" + id + ")");
    }

    private Set<ModuleId> unknownDependencies(Module module) {
        Set<ModuleId> unknown = new LinkedHashSet<>();
        for (ModuleId dependency : module.descriptor().dependencies()) {
            if (registry.get(dependency).isEmpty()) {
                unknown.add(dependency);
            }
        }
        return unknown;
    }

    private Set<ModuleId> unsatisfiedDependencies(Module module) {
        Set<ModuleId> unsatisfied = new LinkedHashSet<>();
        for (ModuleId dependency : module.descriptor().dependencies()) {
            if (registry.get(dependency).isEmpty() || registry.state(dependency) != ModuleState.ENABLED) {
                unsatisfied.add(dependency);
            }
        }
        return unsatisfied;
    }

    /**
     * Orders {@code modules} so every module comes after the modules it
     * depends on (Kahn's algorithm), breaking ties by registration order.
     * Dependencies on a module outside {@code modules} are not ordering
     * constraints here - {@link #unknownDependencies}/{@link #unsatisfiedDependencies}
     * handle those separately, with a per-module FAILED outcome instead of
     * blocking the whole sort.
     */
    private List<Module> topologicalOrder(Collection<Module> modules) {
        Map<ModuleId, Module> byId = new LinkedHashMap<>();
        for (Module module : modules) {
            byId.put(module.descriptor().id(), module);
        }

        Map<ModuleId, Integer> inDegree = new LinkedHashMap<>();
        Map<ModuleId, List<ModuleId>> dependents = new LinkedHashMap<>();
        for (ModuleId id : byId.keySet()) {
            inDegree.put(id, 0);
            dependents.put(id, new ArrayList<>());
        }
        for (Module module : byId.values()) {
            ModuleId id = module.descriptor().id();
            for (ModuleId dependency : module.descriptor().dependencies()) {
                if (!byId.containsKey(dependency)) {
                    continue;
                }
                dependents.get(dependency).add(id);
                inDegree.merge(id, 1, Integer::sum);
            }
        }

        Deque<ModuleId> ready = new ArrayDeque<>();
        for (ModuleId id : byId.keySet()) {
            if (inDegree.get(id) == 0) {
                ready.add(id);
            }
        }

        List<Module> ordered = new ArrayList<>(byId.size());
        while (!ready.isEmpty()) {
            ModuleId id = ready.poll();
            ordered.add(byId.get(id));
            for (ModuleId dependent : dependents.get(id)) {
                if (inDegree.merge(dependent, -1, Integer::sum) == 0) {
                    ready.add(dependent);
                }
            }
        }

        if (ordered.size() != byId.size()) {
            Set<ModuleId> cyclic = new LinkedHashSet<>(byId.keySet());
            ordered.forEach(module -> cyclic.remove(module.descriptor().id()));
            throw new IllegalStateException("Circular module dependency detected among: " + cyclic);
        }
        return ordered;
    }
}
