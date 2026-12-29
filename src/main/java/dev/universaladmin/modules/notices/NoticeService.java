package dev.universaladmin.modules.notices;

import dev.universaladmin.localization.LocaleScope;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.notice.NoticeReceipt;
import dev.universaladmin.notice.NoticeSource;
import dev.universaladmin.notice.PlayerNotices;
import dev.universaladmin.scheduler.TaskScheduler;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import java.util.function.UnaryOperator;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.stream.Collectors;
import org.bukkit.Bukkit;
import org.bukkit.entity.Player;

/**
 * Keeps what a player should hear about and tells them once they are there.
 *
 * <p><b>Shown once is done.</b> A notice counts as seen when it was shown to a
 * player who demonstrably plays: they have been here for a moment and walked
 * a block or wrote in the chat. While an auth plugin asks for a password or
 * somebody is frozen both are refused, so nothing is shown and nothing gets
 * lost. Repeating it until the click on "Understood"
 * would nag everybody who read it and did not click, on every server of a
 * network; so the click only adds that they confirmed it.
 *
 * <p>Nothing is shown twice: whoever marks a line in the database first may
 * show it.
 */
public final class NoticeService implements PlayerNotices {

    /** After this long nobody is told any more, and staff no longer see whether it was read. */
    static final Duration KEPT = Duration.ofDays(365);
    /** The lines other plugins write on joining are through by then. */
    static final Duration READABLE_AFTER = Duration.ofSeconds(3);
    /** More would push each other out of the chat; the rest comes the next time. */
    static final int SHOWN_AT_ONCE = 8;
    private static final int LOOKED_AT = 50;

    private final NoticeRepository repository;
    private final SettingsService settings;
    private final MessageService messages;
    private final TaskScheduler scheduler;
    private final Predicate<UUID> frozen;
    private final Clock clock;
    private final Logger logger;
    private final NoticeMessage message;

    private final Map<String, NoticeSource> sources = new ConcurrentHashMap<>();
    /** Who joined and has not done anything yet. */
    private final Map<UUID, Arrival> arriving = new ConcurrentHashMap<>();
    /** Marked as seen and handed to the main thread, which may never get to it: see {@link #stop}. */
    private final Set<Claim> onTheirWay = ConcurrentHashMap.newKeySet();
    private volatile boolean stopped;

    /** @param told what they were told directly since; seen as soon as it is clear that it was they who read it */
    private record Arrival(Player player, Instant at, Set<NoticeRecord> told) {
    }

    /** What this server marked as seen at {@code at}, to show it. */
    private record Claim(List<NoticeRecord> notices, Instant at) {
    }

    NoticeService(NoticeRepository repository, SettingsService settings, MessageService messages, TaskScheduler scheduler,
            Predicate<UUID> frozen, Clock clock, Logger logger) {
        this.repository = repository;
        this.settings = settings;
        this.messages = messages;
        this.scheduler = scheduler;
        this.frozen = frozen;
        this.clock = clock;
        this.logger = logger;
        this.message = new NoticeMessage(messages);
    }

    @Override
    public void register(NoticeSource source) {
        sources.put(source.kind(), source);
    }

    @Override
    public void unregister(NoticeSource source) {
        sources.remove(source.kind(), source);
    }

    @Override
    public void happened(String kind, long ref, UUID playerId, Instant happenedAt) {
        logFailure(repository.add(NoticeRecord.waiting(kind, ref, playerId, happenedAt)));
    }

    @Override
    public void told(String kind, long ref, UUID playerId, Instant happenedAt) {
        NoticeRecord notice = NoticeRecord.waiting(kind, ref, playerId, happenedAt);
        Arrival arrival = arriving.get(playerId);
        if (arrival == null) {
            seen(notice);
        } else {
            arrival.told().add(notice);
        }
    }

    private void seen(NoticeRecord notice) {
        logFailure(repository.seen(notice.seen(clock.instant())));
    }

    @Override
    public CompletableFuture<Map<Long, NoticeReceipt>> receipts(String kind, Collection<Long> refs) {
        CompletableFuture<List<NoticeRecord>> found = repository.find(kind, refs);
        logFailure(found);
        return found.thenApply(notices -> notices.stream().collect(Collectors.toMap(NoticeRecord::ref, NoticeRecord::receipt)));
    }

    /** Lines nobody asks about any more. */
    void cleanUp() {
        logFailure(repository.deleteOlderThan(clock.instant().minus(KEPT)));
    }

    void joined(Player player) {
        arriving.put(player.getUniqueId(), new Arrival(player, clock.instant(), ConcurrentHashMap.newKeySet()));
    }

    /** A second login has joined by the time the first one quits. */
    void left(Player player) {
        arriving.computeIfPresent(player.getUniqueId(), (id, arrival) -> arrival.player() == player ? null : arrival);
    }

    /** {@code player} did something only somebody who plays can do. Asked for every block walked, so it answers from memory. */
    void plays(Player player) {
        Arrival arrival = arriving.get(player.getUniqueId());
        if (arrival == null || clock.instant().isBefore(arrival.at().plus(READABLE_AFTER)) || frozen.test(player.getUniqueId())) {
            return;
        }
        if (arriving.remove(player.getUniqueId(), arrival)) {
            tell(player, arrival.told());
        }
    }

    /** One of the notices with the line it becomes, still without its age. */
    private record Line(NoticeRecord notice, UnaryOperator<String> text) {
    }

    /** @param told what they have already been told directly: not repeated, unless there is a message with something older anyway */
    private void tell(Player player, Set<NoticeRecord> told) {
        UUID id = player.getUniqueId();
        Duration waitFor = settings.get(NoticesSettings.WAIT_FOR);
        CompletableFuture<List<Line>> found = waitFor.isZero() ? CompletableFuture.completedFuture(List.of())
                : repository.findWaiting(id, clock.instant().minus(waitFor), LOOKED_AT).thenCompose(waiting -> lines(id, waiting));
        logFailure(found.thenAccept(lines -> {
            if (lines.stream().allMatch(line -> told.stream().anyMatch(line.notice()::sameAs))) {
                told.forEach(this::seen);
            } else {
                scheduler.runOnMainThread(() -> show(player, lines));
            }
        }));
    }

    /** What {@code waiting} says today; what has settled itself is struck off. */
    private CompletableFuture<List<Line>> lines(UUID playerId, List<NoticeRecord> waiting) {
        Map<String, List<NoticeRecord>> byKind = waiting.stream()
                .collect(Collectors.groupingBy(NoticeRecord::kind, LinkedHashMap::new, Collectors.toList()));
        Map<NoticeRecord, UnaryOperator<String>> texts = new ConcurrentHashMap<>();
        List<CompletableFuture<Void>> asked = new ArrayList<>();
        byKind.forEach((kind, notices) -> {
            NoticeSource source = sources.get(kind);
            if (source == null || !source.tellsHere()) {
                return;
            }
            asked.add(source.texts(playerId, notices.stream().map(NoticeRecord::ref).toList()).thenAccept(found -> {
                List<NoticeRecord> settled = new ArrayList<>();
                for (NoticeRecord notice : notices) {
                    UnaryOperator<String> text = found.get(notice.ref());
                    if (text == null) {
                        settled.add(notice);
                    } else {
                        texts.put(notice, text);
                    }
                }
                if (!settled.isEmpty()) {
                    logFailure(repository.delete(settled));
                }
            }).exceptionally(error -> {
                // The other kinds are told all the same, these the next time.
                logger.log(Level.WARNING, "Could not read what waits for " + playerId + " (" + kind + ")", error);
                return null;
            }));
        });
        return CompletableFuture.allOf(asked.toArray(CompletableFuture[]::new)).thenApply(ignored -> waiting.stream()
                .filter(texts::containsKey).map(notice -> new Line(notice, texts.get(notice))).toList());
    }

    private void show(Player player, List<Line> lines) {
        if (!isHere(player)) {
            return;
        }
        if (frozen.test(player.getUniqueId())) {
            joined(player);
            return;
        }
        List<Line> chosen = lines.stream().limit(SHOWN_AT_ONCE).toList();
        int more = lines.size() - chosen.size();
        Instant now = clock.instant();
        logFailure(repository.claim(chosen.stream().map(Line::notice).toList(), now).thenAccept(claimed -> {
            if (claimed.isEmpty()) {
                return;
            }
            Claim claim = new Claim(claimed, now);
            onTheirWay.add(claim);
            if (stopped) {
                release(claim); // stop() may have been through already
                return;
            }
            try {
                scheduler.runOnMainThread(() -> send(player, chosen, claim, more));
            } catch (RuntimeException e) {
                logger.log(Level.FINE, "The server stops, what waits for a player is told the next time", e);
                release(claim);
            }
        }));
    }

    /**
     * The module is disabled. What was handed to the main thread in the last
     * tick before that is never shown any more, so it waits on.
     */
    void stop() {
        stopped = true;
        onTheirWay.forEach(this::release);
    }

    private void release(Claim claim) {
        if (onTheirWay.remove(claim)) {
            logFailure(repository.release(claim.notices(), claim.at()));
        }
    }

    /** @param claim those of {@code chosen} no other server was faster with */
    private void send(Player player, List<Line> chosen, Claim claim, int more) {
        if (!isHere(player)) {
            release(claim);
            return;
        }
        if (!onTheirWay.remove(claim)) {
            return;
        }
        List<NoticeRecord> claimed = claim.notices();
        Instant now = claim.at();
        LocaleScope.run(messages.localeOf(player), () -> player.sendMessage(message.of(
                chosen.stream().filter(line -> claimed.contains(line.notice()))
                        .map(line -> line.text().apply(message.ago(Duration.between(line.notice().happenedAt(), now)))).toList(),
                more, () -> confirm(player, claimed))));
    }

    void confirm(Player player, List<NoticeRecord> notices) {
        logFailure(repository.confirm(notices, clock.instant()).thenRun(() -> scheduler.runOnMainThread(() ->
                LocaleScope.run(messages.localeOf(player), () -> player.sendMessage(message.text("notices.confirmed"))))));
    }

    /** Not {@code isOnline()}: that is true for a player who has logged in again since. */
    private static boolean isHere(Player player) {
        return Bukkit.getPlayer(player.getUniqueId()) == player;
    }

    private void logFailure(CompletableFuture<?> work) {
        work.exceptionally(error -> {
            logger.log(Level.WARNING, "Could not read or save what waits for a player", error);
            return null;
        });
    }
}
