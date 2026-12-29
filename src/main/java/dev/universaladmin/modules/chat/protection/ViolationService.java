package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.punishment.TemplatePunisher;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * What follows when the chat protection found something: the violation goes on
 * the list, staff are told, and a player who does not stop is punished with a
 * template of the Moderation module - each as far as the rule's settings ask
 * for it.
 *
 * <p>Counts per server and in memory; a restart starts at zero. Safe on any
 * thread.
 */
public final class ViolationService {

    /** Somebody who sends ten messages a second must not fill the list or the staff's chat with them. */
    private static final Duration SAVE_INTERVAL = Duration.ofSeconds(1);
    private static final Duration NOTICE_INTERVAL = Duration.ofSeconds(10);
    private static final Duration LONGEST_WITHIN = Duration.ofDays(1);

    /**
     * The player who wrote something.
     *
     * @param shownName the name other players see - a nick, or the real name
     */
    public record Offender(UUID id, String realName, String shownName) {
    }

    /** What staff are told. */
    public record Notice(Offender offender, ProtectionRule rule, Surface surface, Reaction reaction, String text) {
    }

    private record PerRule(UUID playerId, ProtectionRule rule) {
    }

    private final SettingsService settings;
    private final ViolationRepository repository;
    private final ServiceRegistry services;
    private final MessageService messages;
    private final Consumer<Notice> staff;
    private final Supplier<String> server;
    private final Logger logger;
    private final Clock clock;

    private final Map<PerRule, Instant> lastSaved = new ConcurrentHashMap<>();
    private final Map<PerRule, Instant> lastNotice = new ConcurrentHashMap<>();
    private final Map<PerRule, Deque<Instant>> counted = new ConcurrentHashMap<>();

    /**
     * @param staff  tells staff; only called for rules that do that, and not more often than useful
     * @param server the name of this server in the network, or {@code null} without network mode
     */
    public ViolationService(SettingsService settings, ViolationRepository repository, ServiceRegistry services, MessageService messages,
            Consumer<Notice> staff, Supplier<String> server, Logger logger, Clock clock) {
        this.settings = settings;
        this.repository = repository;
        this.services = services;
        this.messages = messages;
        this.staff = staff;
        this.server = server;
        this.logger = logger;
        this.clock = clock;
    }

    /** Takes everything the rules found in {@code text}, which {@code offender} just wrote. */
    public void report(Offender offender, Surface surface, String text, List<ChatProtection.Hit> hits) {
        Instant now = clock.instant();
        for (ChatProtection.Hit hit : hits) {
            PerRule key = new PerRule(offender.id(), hit.rule());
            if (!settings.get(ProtectionSettings.KEEP_VIOLATIONS).isZero() && passes(lastSaved, key, now, SAVE_INTERVAL)) {
                save(new Violation(0, server.get(), offender.id(), offender.realName(), offender.shownName(), hit.rule(), surface,
                        hit.reaction(), text, hit.detail(), now));
            }
            if (settings.get(ProtectionSettings.of(hit.rule()).notifyStaff()) && passes(lastNotice, key, now, NOTICE_INTERVAL)) {
                staff.accept(new Notice(offender, hit.rule(), surface, hit.reaction(), text));
            }
            punishIfDue(offender, key, now);
        }
    }

    public CompletableFuture<List<Violation>> recent(ProtectionRule rule, int limit) {
        return repository.recent(rule, limit);
    }

    public CompletableFuture<List<Violation>> byPlayer(UUID playerId, int limit) {
        return repository.byPlayer(playerId, limit);
    }

    /** The templates a rule can punish with; none while the Moderation module is switched off. */
    public List<TemplatePunisher.Template> templates() {
        return services.get(TemplatePunisher.class).map(TemplatePunisher::templates).orElse(List.of());
    }

    /** Forgets what no setting can ask about any more, in memory and in the database. */
    public CompletableFuture<Integer> sweep() {
        Instant now = clock.instant();
        lastSaved.values().removeIf(at -> at.isBefore(now.minus(SAVE_INTERVAL)));
        lastNotice.values().removeIf(at -> at.isBefore(now.minus(NOTICE_INTERVAL)));
        for (PerRule key : counted.keySet()) {
            counted.computeIfPresent(key, (same, times) -> {
                times.removeIf(at -> at.isBefore(now.minus(LONGEST_WITHIN)));
                return times.isEmpty() ? null : times;
            });
        }
        return repository.deleteBefore(now.minus(settings.get(ProtectionSettings.KEEP_VIOLATIONS)));
    }

    private static boolean passes(Map<PerRule, Instant> last, PerRule key, Instant now, Duration interval) {
        boolean[] passed = new boolean[1];
        last.compute(key, (same, before) -> {
            passed[0] = before == null || !now.isBefore(before.plus(interval));
            return passed[0] ? now : before;
        });
        return passed[0];
    }

    private void save(Violation violation) {
        repository.save(violation).exceptionally(error -> {
            logger.log(Level.WARNING, "Could not save a chat violation of " + violation.playerName(), error);
            return null;
        });
    }

    private void punishIfDue(Offender offender, PerRule key, Instant now) {
        ProtectionSettings.RuleKeys keys = ProtectionSettings.of(key.rule());
        int after = settings.get(keys.punishAfter());
        String template = settings.get(keys.punishTemplate()).trim();
        if (after <= 0 || template.isEmpty()) {
            return;
        }
        Duration within = settings.get(keys.punishWithin());
        boolean[] due = new boolean[1];
        counted.compute(key, (same, known) -> {
            Deque<Instant> times = known == null ? new ArrayDeque<>() : known;
            times.removeIf(at -> at.isBefore(now.minus(within)));
            times.addLast(now);
            due[0] = times.size() >= after;
            // The next punishment needs just as many violations again.
            return due[0] ? null : times;
        });
        if (due[0]) {
            punish(offender, key.rule(), template, after, within);
        }
    }

    private void punish(Offender offender, ProtectionRule rule, String template, int violations, Duration within) {
        Optional<TemplatePunisher> punisher = services.get(TemplatePunisher.class);
        if (punisher.isEmpty()) {
            logger.warning("Could not punish " + offender.realName() + " for \"" + rule.id()
                    + "\" in the chat: the Moderation module is switched off.");
            return;
        }
        // Stored with the punishment, so in the server's language like every reason.
        String issuer = messages.get(MessageKey.of("chat.protection.issuer"));
        String note = messages.get(MessageKey.of("chat.protection.punish-note"), violations, SettingTypes.DURATION.format(within));
        punisher.get().punish(issuer, offender.id(), template, note).whenComplete((result, error) -> {
            if (error != null) {
                logger.log(Level.WARNING, "Could not punish " + offender.realName() + " with the template \"" + template + "\"", error);
            } else if (result instanceof ActionResult.Failure<?> failure) {
                logger.warning("Could not punish " + offender.realName() + " with the template \"" + template + "\" (chat.protection."
                        + rule.id() + ".punish.template): " + MessageComponents.plain(
                                ComponentMessages.render(ResultMessages.failure(messages, failure))));
            }
        });
    }
}
