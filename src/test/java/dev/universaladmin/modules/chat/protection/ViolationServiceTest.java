package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.core.ServiceRegistry;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.punishment.TemplatePunisher;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class ViolationServiceTest {

    private static final ViolationService.Offender OFFENDER = new ViolationService.Offender(UUID.randomUUID(), "Steve", "Alex");

    /** Keeps violations in a list. */
    private static final class Repository implements ViolationRepository {

        private final List<Violation> saved = new ArrayList<>();
        private Instant deletedBefore;

        @Override
        public CompletableFuture<Void> save(Violation violation) {
            saved.add(violation);
            return CompletableFuture.completedFuture(null);
        }

        @Override
        public CompletableFuture<List<Violation>> recent(ProtectionRule rule, int limit) {
            return CompletableFuture.completedFuture(List.copyOf(saved));
        }

        @Override
        public CompletableFuture<List<Violation>> byPlayer(UUID playerId, int limit) {
            return recent(null, limit);
        }

        @Override
        public CompletableFuture<Integer> deleteBefore(Instant cutoff) {
            deletedBefore = cutoff;
            return CompletableFuture.completedFuture(0);
        }
    }

    private final ProtectionFixture fixture = new ProtectionFixture();
    private final Repository repository = new Repository();
    private final ServiceRegistry services = new ServiceRegistry();
    private final List<ViolationService.Notice> notices = new ArrayList<>();
    private final List<String> punishments = new ArrayList<>();
    private final List<String> spared = new ArrayList<>();
    private int written;
    private ViolationService violations;

    @BeforeEach
    void setUp() {
        MessageService messages = mock(MessageService.class);
        when(messages.get(any(), any(Object[].class))).thenAnswer(call -> call.getArgument(0).toString());
        ViolationService.Staff staff = new ViolationService.Staff() {
            @Override
            public void found(ViolationService.Notice notice) {
                notices.add(notice);
            }

            @Override
            public void isProtected(ViolationService.Offender offender, ProtectionRule rule, int violations, Duration within) {
                spared.add(offender.realName() + " " + rule.id() + " " + violations + " " + within);
            }
        };
        violations = new ViolationService(fixture.settings, repository, services, messages, staff, () -> "lobby",
                Logger.getAnonymousLogger(), fixture.clock);
    }

    private void withPunisher() {
        withPunisher(ActionResult.success(null));
    }

    private void withPunisher(ActionResult<?> result) {
        services.register(TemplatePunisher.class, new TemplatePunisher() {
            @Override
            public List<Template> templates() {
                return List.of(new Template("spam", "Spam"));
            }

            @Override
            public CompletableFuture<? extends ActionResult<?>> punish(String issuer, UUID targetId, String template, String note) {
                punishments.add(template + " " + targetId);
                return CompletableFuture.completedFuture(result);
            }
        });
    }

    /** Another text every time. */
    private void violate(ProtectionRule... rules) {
        violate(Surface.CHAT, "text " + written++, rules);
    }

    private void violate(Surface surface, String text, ProtectionRule... rules) {
        violations.report(OFFENDER, surface, text, Stream.of(rules).map(rule -> new ChatProtection.Hit(rule, Reaction.BLOCK, "detail")).toList());
    }

    private void punishAfter(int times, String template, ProtectionRule... rules) {
        for (ProtectionRule rule : rules) {
            fixture.with(rule.id() + ".punish.after", times).with(rule.id() + ".punish.template", template);
        }
    }

    @Test
    void savesWhatHappenedUnderTheRealName() {
        violate(ProtectionRule.ADVERTISING);

        Violation saved = repository.saved.getFirst();
        assertEquals("Steve", saved.playerName());
        assertEquals(OFFENDER.shownName(), saved.shownName());
        assertEquals("lobby", saved.server());
        assertEquals("text 0", saved.text());
        assertEquals("detail", saved.detail());
        assertEquals(fixture.clock.instant(), saved.createdAt());
    }

    @Test
    void savesNothingIfViolationsAreNotKept() {
        fixture.with("keep-violations", "0s");

        violate(ProtectionRule.ADVERTISING);

        assertEquals(List.of(), repository.saved);
        assertEquals(1, notices.size());
    }

    @Test
    void aSpammerFillsNeitherTheListNorTheStaffsChat() {
        for (int i = 0; i < 50; i++) {
            violate(ProtectionRule.ADVERTISING);
            fixture.clock.pass(Duration.ofMillis(100));
        }

        assertEquals(5, repository.saved.size());
        assertEquals(1, notices.size());
        fixture.clock.pass(Duration.ofSeconds(6));
        violate(ProtectionRule.ADVERTISING);
        assertEquals(2, notices.size());
    }

    @Test
    void staffAreOnlyToldAboutRulesThatAskForIt() {
        violate(ProtectionRule.CAPS);
        violate(ProtectionRule.ADVERTISING);

        assertEquals(List.of(ProtectionRule.ADVERTISING), notices.stream().map(ViolationService.Notice::rule).toList());
    }

    @Test
    void punishesNobodyByDefault() {
        withPunisher();
        for (int i = 0; i < 100; i++) {
            violate(ProtectionRule.ADVERTISING);
        }

        assertEquals(List.of(), punishments);
    }

    @Test
    void punishesAfterEnoughViolationsWithinTheTimeAndThenStartsAgain() {
        withPunisher();
        fixture.with("flood.punish.after", 3).with("flood.punish.within", "1m").with("flood.punish.template", "spam");

        violate(ProtectionRule.FLOOD);
        violate(ProtectionRule.FLOOD);
        fixture.clock.pass(Duration.ofSeconds(61));
        violate(ProtectionRule.FLOOD);
        violate(ProtectionRule.REPEAT);
        violate(ProtectionRule.FLOOD);
        assertEquals(List.of(), punishments);

        violate(ProtectionRule.FLOOD);
        assertEquals(List.of("spam " + OFFENDER.id()), punishments);
        violate(ProtectionRule.FLOOD);
        violate(ProtectionRule.FLOOD);
        assertEquals(1, punishments.size());
        violate(ProtectionRule.FLOOD);
        assertEquals(2, punishments.size());
    }

    /** Shouting an advert is one thing somebody did, however many rules see something in it. */
    @Test
    void oneMessageIsPunishedOnce() {
        withPunisher();
        punishAfter(3, "ads", ProtectionRule.ADVERTISING);
        punishAfter(3, "spam", ProtectionRule.STRETCHED, ProtectionRule.CAPS);

        violate(ProtectionRule.CAPS);
        for (int i = 0; i < 2; i++) {
            violate(ProtectionRule.STRETCHED, ProtectionRule.CAPS);
        }
        assertEquals(List.of("spam " + OFFENDER.id()), punishments, "for capitals; repeated letters are at two");

        violate(ProtectionRule.ADVERTISING, ProtectionRule.CAPS);
        violate(ProtectionRule.ADVERTISING, ProtectionRule.CAPS);
        violate(ProtectionRule.ADVERTISING, ProtectionRule.STRETCHED, ProtectionRule.CAPS);
        assertEquals(List.of("spam " + OFFENDER.id(), "ads " + OFFENDER.id()), punishments, "the first in the order of the rules");

        // The others have counted this one: the next is enough for them.
        violate(ProtectionRule.CAPS);
        assertEquals(3, punishments.size());
    }

    /** Three clicks on one item in an anvil. */
    @Test
    void theSameTextAgainAtOnceCountsOnce() {
        withPunisher();
        punishAfter(2, "ads", ProtectionRule.ADVERTISING);

        for (int i = 0; i < 4; i++) {
            violate(Surface.ANVIL, "example.com", ProtectionRule.ADVERTISING);
            fixture.clock.pass(Duration.ofMillis(1200));
        }
        assertEquals(List.of(), punishments);
        assertEquals(1, repository.saved.size());

        fixture.clock.pass(Duration.ofSeconds(1));
        violate(Surface.ANVIL, "example.com", ProtectionRule.ADVERTISING);
        assertEquals(1, punishments.size(), "after some seconds it is on purpose");
        violate(Surface.ANVIL, "example.com", ProtectionRule.ADVERTISING);
        violate(Surface.SIGN, "example.com", ProtectionRule.ADVERTISING);
        violate(Surface.SIGN, "example.net", ProtectionRule.ADVERTISING);
        assertEquals(2, punishments.size(), "somewhere else or something else");
    }

    @Test
    void staffHearOncePerLimitThatSomebodyIsProtected() {
        withPunisher(ActionResult.failure(ActionResult.FailureReason.NOT_PERMITTED, MessageKey.of("ranks.too-high")));
        punishAfter(2, "ads", ProtectionRule.ADVERTISING);

        violate(ProtectionRule.ADVERTISING);
        violate(ProtectionRule.ADVERTISING);
        violate(ProtectionRule.ADVERTISING);
        assertEquals(List.of("Steve advertising 2 PT10M"), spared);
        violate(ProtectionRule.ADVERTISING);
        assertEquals(2, spared.size());
    }

    @Test
    void whatElseCannotBeDoneIsNoProtection() {
        withPunisher(ActionResult.failure(ActionResult.FailureReason.NOT_FOUND, "no such template"));
        punishAfter(1, "ads", ProtectionRule.ADVERTISING);

        violate(ProtectionRule.ADVERTISING);

        assertEquals(List.of(), spared);
    }

    @Test
    void sweepingWhileCountingLosesNothing() {
        withPunisher();
        fixture.with("flood.punish.after", 2).with("flood.punish.template", "spam");

        violate(ProtectionRule.FLOOD);
        violations.sweep();
        violate(ProtectionRule.FLOOD);

        assertEquals(1, punishments.size());
        assertEquals(fixture.clock.instant().minus(Duration.ofDays(30)), repository.deletedBefore);
    }

    @Test
    void withoutTheModerationModuleThereAreNoTemplatesAndNothingBreaks() {
        fixture.with("flood.punish.after", 1).with("flood.punish.template", "spam");

        violate(ProtectionRule.FLOOD);

        assertTrue(violations.templates().isEmpty());
    }
}
