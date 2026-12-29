package dev.universaladmin.modules.chat.protection;

import dev.universaladmin.modules.chat.protection.detect.AddressDetector;
import dev.universaladmin.modules.chat.protection.detect.AllowedAddresses;
import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.CapitalLetters;
import dev.universaladmin.modules.chat.protection.detect.Effort;
import dev.universaladmin.modules.chat.protection.detect.FoldedText;
import dev.universaladmin.modules.chat.protection.detect.Similarity;
import dev.universaladmin.modules.chat.protection.detect.Span;
import dev.universaladmin.modules.chat.protection.detect.StretchedLetters;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingsService;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;

/**
 * Decides what happens to what a player wrote: runs the {@link ProtectionRule
 * rules} one after the other, lets each change the text, and stops at the
 * first that blocks it. Knows nothing about Bukkit or about who is told -
 * {@link ProtectionListener} brings the messages, {@link ViolationService}
 * takes what was found.
 *
 * <p>Runs for every message on the chat thread: settings are read from memory,
 * the word list and the allow list are prepared once, and no detector takes
 * more than linear time. Safe on any thread.
 */
public final class ChatProtection {

    /**
     * Something a player wrote.
     *
     * @param recipient   whom a private message is for, in any form that is the same every time; empty for everybody
     * @param exempt      rules the player does not have to follow
     * @param playerNames names of online players in lower case; they are never held against a message
     */
    public record Message(
            UUID playerId, String text, Surface surface, String recipient, Set<ProtectionRule> exempt, Set<String> playerNames) {

        public Message(UUID playerId, String text, Surface surface, Set<ProtectionRule> exempt, Set<String> playerNames) {
            this(playerId, text, surface, "", exempt, playerNames);
        }
    }

    /** What a rule found: {@code detail} is the address, the entry of the word list, the number of messages, ... */
    public record Hit(ProtectionRule rule, Reaction reaction, String detail) {
    }

    /**
     * @param text  what to send instead - the original if nothing was replaced
     * @param edits how to get there, one list per rule that replaced something, each for the text the one before left
     */
    public record Verdict(String text, List<Hit> hits, boolean blocked, List<List<TextEdit>> edits) {

        public boolean changed() {
            return !edits.isEmpty();
        }

        /** Whether something was replaced that nobody else may read. */
        public boolean hidesOriginal() {
            return hits.stream().anyMatch(hit -> hit.reaction() == Reaction.REPLACE && hit.rule().hidesOriginal());
        }

        /** The hit that blocked the message; only if it is {@link #blocked}. */
        public Hit blockedBy() {
            return hits.getLast();
        }
    }

    /** What a rule says about a text, whether it ({@code enabled}) or the protection as a whole is on - for {@code /admin filter test}. */
    public record Explanation(ProtectionRule rule, boolean enabled, Reaction reaction, String detail, String result) {
    }

    private record Finding(String detail, List<TextEdit> edits) {
    }

    /** The allow list together with the detector prepared for it. */
    private record Addresses(List<String> allowed, AddressDetector detector) {
    }

    /** So many times as often as anything else: somebody who welcomes five players is no spammer. */
    private static final int COURTESIES = 3;

    private final SettingsService settings;
    private final Supplier<BlockedWords> words;
    private final Clock clock;
    private final MessageHistory history = new MessageHistory();
    private volatile Addresses addresses = new Addresses(List.of(), new AddressDetector(AllowedAddresses.NONE));

    public ChatProtection(SettingsService settings, Supplier<BlockedWords> words, Clock clock) {
        this.settings = settings;
        this.words = words;
        this.clock = clock;
    }

    public boolean enabled() {
        return settings.get(ProtectionSettings.ENABLED);
    }

    /** Whether anything is checked there at all. */
    public boolean checks(Surface surface) {
        return enabled() && switch (surface) {
            case CHAT -> true;
            case COMMAND -> settings.get(ProtectionSettings.COMMANDS);
            case SIGN -> settings.get(ProtectionSettings.SIGNS);
            case BOOK -> settings.get(ProtectionSettings.BOOKS);
            case ANVIL -> settings.get(ProtectionSettings.ANVILS);
        };
    }

    /** Checks {@code message} and, if it may be sent, remembers it for the rules about repeating and flooding. */
    public Verdict check(Message message) {
        return check(message, TextBefore.NOTHING, new Effort());
    }

    /**
     * @param before what was written there already, which is not held against the player
     * @param effort what looking for blocked words may still cost, shared by everything checked in one go
     */
    Verdict check(Message message, TextBefore before, Effort effort) {
        if (message.text().isBlank() || !checks(message.surface())) {
            return new Verdict(message.text(), List.of(), false, List.of());
        }
        Instant now = clock.instant();
        String text = message.text();
        FoldedText folded = FoldedText.of(text);
        String essence = message.surface().conversation() ? Similarity.essence(folded) : "";
        boolean countdown = history.countsDown(message.playerId(), message.recipient(), essence, now);
        List<Hit> hits = new ArrayList<>();
        List<List<TextEdit>> edits = new ArrayList<>();
        for (ProtectionRule rule : ProtectionRule.values()) {
            if (message.exempt().contains(rule) || !message.surface().conversation() && !rule.checksWrittenText()
                    || !settings.get(ProtectionSettings.of(rule).enabled())) {
                continue;
            }
            Finding finding = switch (rule) {
                case FLOOD -> countdown ? null : flood(message.playerId(), now);
                case REPEAT -> repeat(message, essence, now);
                default -> inText(rule, text, folded, message.playerNames(), !edits.isEmpty(), before, effort);
            };
            if (finding == null) {
                continue;
            }
            Reaction reaction = settings.get(ProtectionSettings.of(rule).reaction());
            hits.add(new Hit(rule, reaction, finding.detail()));
            if (reaction == Reaction.BLOCK) {
                return new Verdict(message.text(), List.copyOf(hits), true, List.of());
            }
            if (reaction == Reaction.REPLACE && !finding.edits().isEmpty()) {
                edits.add(finding.edits());
                text = TextEdit.apply(text, finding.edits());
                folded = FoldedText.of(text);
            }
        }
        if (message.surface().conversation()) {
            history.sent(message.playerId(), message.recipient(), essence, countdown, now);
        }
        return new Verdict(text, List.copyOf(hits), false, List.copyOf(edits));
    }

    /** What every rule that looks at the text itself says about {@code text}, on its own; nothing is remembered. */
    public List<Explanation> explain(String text, Set<String> playerNames) {
        FoldedText folded = FoldedText.of(text);
        List<Explanation> explanations = new ArrayList<>();
        for (ProtectionRule rule : ProtectionRule.values()) {
            Finding finding = inText(rule, text, folded, playerNames, false, TextBefore.NOTHING, new Effort());
            if (finding != null) {
                ProtectionSettings.RuleKeys keys = ProtectionSettings.of(rule);
                explanations.add(new Explanation(rule, settings.get(keys.enabled()), settings.get(keys.reaction()),
                        finding.detail(), TextEdit.apply(text, finding.edits())));
            }
        }
        return explanations;
    }

    /** Forgets messages no rule asks about any more. */
    public void sweep() {
        history.forgetBefore(clock.instant().minus(ProtectionSettings.LONGEST_WITHIN));
    }

    /** @param starred whether {@code text} may have stars that a rule before put there */
    private Finding inText(ProtectionRule rule, String text, FoldedText folded, Set<String> playerNames, boolean starred,
            TextBefore before, Effort effort) {
        return switch (rule) {
            case ADVERTISING -> {
                List<AddressDetector.Address> found = before.added(rule, text, addressDetector().find(folded), AddressDetector.Address::span,
                        old -> addressDetector().find(FoldedText.of(old)));
                yield found.isEmpty() ? null
                        : new Finding(found.getFirst().text(), TextEdit.stars(text, found.stream().map(AddressDetector.Address::span).toList()));
            }
            case WORDS -> {
                BlockedWords entries = words.get();
                List<BlockedWords.Match> found = before.added(rule, text, entries.find(text, folded, playerNames, effort),
                        BlockedWords.Match::span, old -> entries.find(old, FoldedText.of(old), playerNames, effort));
                if (!before.nothing() && effort.exhausted()) {
                    // Perhaps not all of what was there has been read: nobody can tell whose this is.
                    yield null;
                }
                yield found.isEmpty() ? null
                        : new Finding(found.getFirst().entry(), TextEdit.stars(text, found.stream().map(BlockedWords.Match::span).toList()));
            }
            case STRETCHED -> {
                List<Span> surplus = StretchedLetters.surplus(text, settings.get(ProtectionSettings.STRETCHED_MAX), playerNames).stream()
                        .filter(span -> !starred || text.charAt(span.start()) != '*')
                        .toList();
                yield surplus.isEmpty() ? null
                        : new Finding(new String(Character.toChars(text.codePointAt(surplus.getFirst().start()))), TextEdit.cuts(surplus));
            }
            case CAPS -> {
                int percent = CapitalLetters.percent(text, settings.get(ProtectionSettings.CAPS_MIN_LETTERS), playerNames);
                yield percent < settings.get(ProtectionSettings.CAPS_PERCENT) ? null
                        : new Finding(percent + " %", List.of(new TextEdit(0, text.length(), CapitalLetters.lowered(text, playerNames))));
            }
            case FLOOD, REPEAT -> null;
        };
    }

    private Finding flood(UUID playerId, Instant now) {
        Duration within = settings.get(ProtectionSettings.FLOOD_WITHIN);
        int count = history.count(playerId, within, now) + 1;
        return count <= settings.get(ProtectionSettings.FLOOD_MESSAGES) ? null : new Finding(times(count, within), List.of());
    }

    private Finding repeat(Message message, String essence, Instant now) {
        if (Similarity.letters(essence) < settings.get(ProtectionSettings.REPEAT_MIN_LETTERS)) {
            return null;
        }
        Duration within = settings.get(ProtectionSettings.REPEAT_WITHIN);
        int count = history.count(message.playerId(), within, now, message.recipient(), essence,
                settings.get(ProtectionSettings.REPEAT_SIMILARITY)) + 1;
        int times = settings.get(ProtectionSettings.REPEAT_TIMES) * (Similarity.courtesy(essence) ? COURTESIES : 1);
        return count <= times ? null : new Finding(times(count, within), List.of());
    }

    private static String times(int count, Duration within) {
        return count + "x / " + SettingTypes.DURATION.format(within);
    }

    private AddressDetector addressDetector() {
        List<String> allowed = settings.get(ProtectionSettings.ALLOWED_ADDRESSES);
        Addresses current = addresses;
        if (current.allowed() != allowed) {
            current = new Addresses(allowed, new AddressDetector(AllowedAddresses.of(allowed)));
            addresses = current;
        }
        return current.detector();
    }
}
