package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.action.ActionContext;
import dev.universaladmin.action.ActionId;
import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ActionTarget;
import dev.universaladmin.action.Actor;
import dev.universaladmin.action.Source;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.localization.ResultMessages;
import dev.universaladmin.permission.PermissionEvaluator;
import dev.universaladmin.settings.SettingsService;
import dev.universaladmin.status.Nicks;
import java.time.Clock;
import java.time.Instant;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

/** Who may do something to whom, and whose punishments they may lift. */
class RankGuardTest {

    private static final ActionId BAN = ActionId.core("moderation.ban");

    private final UUID actor = UUID.randomUUID();
    private final UUID target = UUID.randomUUID();
    private final FakeServer server = new FakeServer(null);
    private final StaffRepository repository = mock(StaffRepository.class);
    private final SettingsService settings = mock(SettingsService.class);
    private final Nicks nicks = mock(Nicks.class, Mockito.CALLS_REAL_METHODS);
    private StaffDirectory staff;
    private RankGuard guard;

    @BeforeEach
    void setUp() {
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of()));
        when(repository.save(any())).thenReturn(CompletableFuture.completedFuture(null));
        when(settings.get(RanksSettings.PROTECT_OPERATORS)).thenReturn(true);
        when(nicks.nick(any())).thenReturn(Optional.empty());
        staff = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        staff.load();
        guard = new RankGuard(staff, settings, server.network, () -> Optional.of(nicks));
    }

    private static ActionContext context(Actor actor) {
        return new ActionContext(actor, Source.COMMAND);
    }

    private ActionContext player(Set<String> permissions) {
        return context(Actor.player(actor, "Actor", node -> permissions.contains(node.value())));
    }

    /** The key of the refusal, "-" without one. */
    private static String key(Optional<ValidationError> objection) {
        return objection.map(refused -> refused.messageKey().value()).orElse("-");
    }

    private String against(Standing own, Standing other) {
        server.online.put(actor, own);
        server.online.put(target, other);
        return key(guard.check(player(Set.of()), BAN, ActionTarget.player(target, "Target")));
    }

    private String lifting(Standing own, Standing issuer) {
        server.online.put(actor, own);
        server.online.put(target, issuer);
        return key(guard.checkUndo(player(Set.of()), BAN, ActionTarget.player(target, "Target")));
    }

    /** The trap: on a server without ranks everything has to stay as it was. */
    @Test
    void whoHasNoStandingIsNeverProtected() {
        for (Standing own : Standing.values()) {
            assertEquals("-", against(own, Standing.NONE), own.name());
        }
    }

    @Test
    void onlyAHigherRankActsAgainstARank() {
        for (Standing other : EnumSet.of(Standing.HELPER, Standing.MODERATOR, Standing.ADMIN, Standing.OWNER)) {
            for (Standing own : Standing.values()) {
                String expected = own.level() > other.level() ? "-"
                        : own.level() == other.level() ? "ranks.refused.equal" : "ranks.refused.higher";
                assertEquals(expected, against(own, other), own + " against " + other);
            }
        }
    }

    @Test
    void anOperatorIsProtectedFromEverybodyBelow() {
        assertEquals("ranks.refused.operator", against(Standing.NONE, Standing.OPERATOR));
        // An operator who was given a rank below it may read this, so it does not say that they are none.
        assertEquals("ranks.refused.higher", against(Standing.ADMIN, Standing.OPERATOR));
        assertEquals("ranks.refused.higher", against(Standing.NONE, Standing.ALL_PERMISSIONS));
    }

    @Test
    void operatorsAmongThemselvesStayAsTheyWere() {
        assertEquals("-", against(Standing.OPERATOR, Standing.OPERATOR));
        assertEquals("-", against(Standing.OPERATOR, Standing.ALL_PERMISSIONS));
        assertEquals("-", against(Standing.ALL_PERMISSIONS, Standing.OPERATOR));
    }

    /** Or giving oneself the highest rank would mean to be below one's own operators. */
    @Test
    void anOwnerStandsAboveOperators() {
        assertEquals("-", against(Standing.OWNER, Standing.OPERATOR));
        assertEquals("ranks.refused.higher", against(Standing.OPERATOR, Standing.OWNER));
    }

    @Test
    void theProtectionOfOperatorsCanBeSwitchedOff() {
        when(settings.get(RanksSettings.PROTECT_OPERATORS)).thenReturn(false);

        assertEquals("-", against(Standing.NONE, Standing.OPERATOR));
        assertEquals("ranks.refused.higher", against(Standing.NONE, Standing.HELPER));
        assertEquals("-", against(Standing.OPERATOR, Standing.ADMIN));
    }

    /** {@code rank} on the lobby, where everything happens, and {@code power} on another server of the network. */
    private RankGuard onTheLobby(Standing rank, Standing power, boolean protectOperators) {
        when(settings.get(RanksSettings.PROTECT_OPERATORS)).thenReturn(protectOperators);
        Instant now = Instant.now();
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of(
                new StaffRecord(target, "server:lobby", "Target", rank, now, now),
                new StaffRecord(target, "server:survival", "Target", power, now, now))));
        FakeServer lobby = new FakeServer("lobby");
        StaffDirectory network = new StaffDirectory(repository, lobby, lobby.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        network.load();
        server.online.forEach(lobby.online::put);
        return new RankGuard(network, settings, lobby.network, Optional::empty);
    }

    /** An update leaves the protection of operators off, and being one somewhere must not cost anybody their rank. */
    @Test
    void aRankCountsAlsoForSomebodyWhoIsAnOperatorOnAnotherServer() {
        ActionTarget admin = ActionTarget.player(target, "Target");
        for (Standing power : List.of(Standing.OPERATOR, Standing.ALL_PERMISSIONS)) {
            for (boolean protectOperators : List.of(true, false)) {
                for (Standing seen : List.of(Standing.NONE, Standing.ADMIN)) {
                    server.online.clear();
                    if (seen != Standing.NONE) {
                        server.online.put(target, seen);
                    }
                    String which = power + ", protected " + protectOperators + ", online " + seen;

                    server.online.put(actor, Standing.HELPER);
                    RankGuard forHelper = onTheLobby(Standing.ADMIN, power, protectOperators);
                    assertEquals("ranks.refused.higher", key(forHelper.check(player(Set.of()), BAN, admin)), which);
                    assertEquals("ranks.refused.undo", key(forHelper.checkUndo(player(Set.of()), BAN, admin)), which);

                    server.online.put(actor, Standing.ADMIN);
                    RankGuard forAdmin = onTheLobby(Standing.ADMIN, power, protectOperators);
                    assertEquals("ranks.refused.equal", key(forAdmin.check(player(Set.of()), BAN, admin)), which);
                    assertEquals("-", key(forAdmin.checkUndo(player(Set.of()), BAN, admin)), which);
                }
            }
        }
    }

    /** "If an operator has a rank, the rank counts" - on whichever server they are one. */
    @Test
    void aRankIsNotRaisedByBeingAnOperatorOnAnotherServer() {
        ActionTarget moderator = ActionTarget.player(target, "Target");
        for (boolean protectOperators : List.of(true, false)) {
            server.online.put(actor, Standing.ADMIN);
            RankGuard forAdmin = onTheLobby(Standing.MODERATOR, Standing.OPERATOR, protectOperators);
            assertEquals("-", key(forAdmin.check(player(Set.of()), BAN, moderator)));
            assertEquals("-", key(forAdmin.checkUndo(player(Set.of()), BAN, moderator)));

            server.online.put(actor, Standing.HELPER);
            RankGuard forHelper = onTheLobby(Standing.MODERATOR, Standing.OPERATOR, protectOperators);
            assertEquals("ranks.refused.higher", key(forHelper.check(player(Set.of()), BAN, moderator)));
            assertEquals("ranks.refused.undo", key(forHelper.checkUndo(player(Set.of()), BAN, moderator)));
        }
    }

    @Test
    void ofTwoRanksTheHigherOneCountsAndWithoutOneTheOperator() {
        ActionTarget player = ActionTarget.player(target, "Target");
        server.online.put(actor, Standing.MODERATOR);

        assertEquals("ranks.refused.higher", key(onTheLobby(Standing.HELPER, Standing.ADMIN, false).check(player(Set.of()), BAN, player)));
        server.online.put(target, Standing.NONE);
        assertEquals("ranks.refused.higher",
                key(onTheLobby(Standing.OPERATOR, Standing.ALL_PERMISSIONS, true).check(player(Set.of()), BAN, player)));
        assertEquals("-", key(onTheLobby(Standing.OPERATOR, Standing.ALL_PERMISSIONS, false).check(player(Set.of()), BAN, player)));
    }

    /** Some permission plugins hand out the permissions a moment after the join. */
    @Test
    void aKnownRankProtectsUntilTheServerIsSureThatItIsGone() {
        staff.saw(target, "Target", Standing.ADMIN, true);
        server.online.put(actor, Standing.HELPER);
        server.online.put(target, Standing.NONE);
        ActionTarget admin = ActionTarget.player(target, "Target");
        StaffTracker tracker = new StaffTracker(staff, server, server.network);

        tracker.look(target, "Target", false);
        assertEquals("ranks.refused.higher", key(guard.check(player(Set.of()), BAN, admin)));

        tracker.look(target, "Target", false);
        assertEquals("-", key(guard.check(player(Set.of()), BAN, admin)));
    }

    @Test
    void offlineCountsWhatTheServerSawLast() {
        staff.saw(target, "Target", Standing.MODERATOR, true);
        server.online.put(actor, Standing.HELPER);

        assertEquals("ranks.refused.higher", key(guard.check(player(Set.of()), BAN, ActionTarget.player(target, "Target"))));

        server.online.put(actor, Standing.ADMIN);
        assertEquals("-", key(guard.check(player(Set.of()), BAN, ActionTarget.player(target, "Target"))));
    }

    @Test
    void anOfflineOperatorIsProtectedWithoutEverHavingJoined() {
        server.operators.put(target, "Target");
        server.online.put(actor, Standing.NONE);

        assertEquals("ranks.refused.operator", key(guard.check(player(Set.of()), BAN, ActionTarget.player(target, "Target"))));
    }

    @Test
    void untilTheRanksAreReadNobodyIsGuessedAt() {
        when(repository.findAll()).thenReturn(new CompletableFuture<>());
        StaffDirectory starting = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        starting.load();
        RankGuard early = new RankGuard(starting, settings, server.network, Optional::empty);
        server.online.put(actor, Standing.OWNER);

        assertEquals("ranks.refused.loading", key(early.check(player(Set.of()), BAN, ActionTarget.player(target, "Target"))));

        // Who is online can be asked themselves.
        server.online.put(target, Standing.NONE);
        assertEquals("-", key(early.check(player(Set.of()), BAN, ActionTarget.player(target, "Target"))));
    }

    @Test
    void discordCountsAsAHelperUnlessARoleIsMappedToARank() {
        server.online.put(target, Standing.HELPER);
        ActionTarget helper = ActionTarget.player(target, "Target");

        ActionContext member = context(Actor.remote("Discord:Mia", node -> node.value().startsWith("universaladmin.")));
        assertEquals("ranks.refused.equal", key(guard.check(member, BAN, helper)));

        // "*" in the bot's config is every permission, not a rank.
        ActionContext everything = context(Actor.remote("Discord:Mia", PermissionEvaluator.allowAll()));
        assertEquals("ranks.refused.equal", key(guard.check(everything, BAN, helper)));

        ActionContext moderator = context(Actor.remote("Discord:Mia", node -> node.value().equals("uarank.moderator")));
        assertEquals("-", key(guard.check(moderator, BAN, helper)));

        server.online.put(target, Standing.NONE);
        assertEquals("-", key(guard.check(member, BAN, helper)));
    }

    @Test
    void whatAHigherRankImposedIsNotLifted() {
        assertEquals("ranks.refused.undo", lifting(Standing.MODERATOR, Standing.ADMIN));
        assertEquals("ranks.refused.undo", lifting(Standing.NONE, Standing.HELPER));
        assertEquals("ranks.refused.undo", lifting(Standing.MODERATOR, Standing.OPERATOR));
        // A colleague may be corrected.
        assertEquals("-", lifting(Standing.MODERATOR, Standing.MODERATOR));
        assertEquals("-", lifting(Standing.ADMIN, Standing.HELPER));
        // Whoever issued it is not among the staff any more.
        assertEquals("-", lifting(Standing.HELPER, Standing.NONE));
    }

    /** Nobody asked for ranks on such a server, and staff there have lifted the bans of operators before. */
    @Test
    void withoutRanksLiftingStaysAsItWas() {
        assertEquals("-", lifting(Standing.NONE, Standing.OPERATOR));
        assertEquals("-", lifting(Standing.NONE, Standing.ALL_PERMISSIONS));
    }

    /** Whoever types the real name must not read the nick, and the other way round. */
    @Test
    void theRefusalNamesNobodyWhoPlaysUnderANick() {
        server.online.put(target, Standing.OWNER);
        when(nicks.nick(target)).thenReturn(Optional.of(new Nicks.Nick(target, "Notch", "Olivia", null, null)));

        for (String typed : List.of("Olivia", "Notch")) {
            ActionTarget owner = ActionTarget.player(target, typed);
            assertEquals(List.of(MessageKey.of("ranks.refused.somebody")), guard.check(player(Set.of()), BAN, owner).orElseThrow().messageArgs());
            assertEquals(List.of(typed), guard.check(player(Set.of("universaladmin.nick.see")), BAN, owner).orElseThrow().messageArgs());
        }
    }

    /** The history names whoever issued it, next to the button this is written on. */
    @Test
    void theRefusalToLiftHasTheNameTheHistoryShows() {
        server.online.put(target, Standing.OWNER);
        when(nicks.nick(target)).thenReturn(Optional.of(new Nicks.Nick(target, "Notch", "Olivia", null, null)));

        assertEquals(List.of("Olivia"),
                guard.checkUndo(player(Set.of()), BAN, ActionTarget.player(target, "Olivia")).orElseThrow().messageArgs());
    }

    @Test
    void theTextWithoutANameReadsWell() {
        assertEquals("<red><white>This player</white> has a higher rank than you.", refusal("en_US"));
        assertEquals("<red><white>Dieser Spieler</white> hat einen höheren Rang als du.", refusal("de_DE"));
    }

    private static String refusal(String language) {
        ActionResult<Void> refused = ActionResult.failure(ActionResult.FailureReason.NOT_PERMITTED,
                MessageKey.of("ranks.refused.higher"), MessageKey.of("ranks.refused.somebody"));
        return ResultMessages.failure(RealMessages.load(language), (ActionResult.Failure<?>) refused);
    }

    /** Actions of extensions may know less about their target than ours do. */
    @Test
    void aTargetWithoutANameOrAnIdDoesNotBreakTheGuard() {
        assertEquals("-", key(guard.check(player(Set.of()), BAN, new ActionTarget(ActionTarget.PLAYER_TYPE, null, null))));

        server.online.put(target, Standing.ADMIN);
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            ValidationError refused = guard.check(player(Set.of()), BAN,
                    new ActionTarget(ActionTarget.PLAYER_TYPE, target.toString(), null)).orElseThrow();
            assertEquals(1, refused.messageArgs().size());
        }
    }

    /** Moving somebody through the network names them; the guard has to find out who that is. */
    @Test
    void aNameAloneIsLookedUpAmongTheStaff() {
        Instant now = Instant.now();
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of(
                new StaffRecord(target, "local", "Olivia", Standing.OWNER, now, now))));
        StaffDirectory known = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        known.load();
        RankGuard asked = new RankGuard(known, settings, server.network, Optional::empty);
        server.online.put(actor, Standing.HELPER);

        assertEquals("ranks.refused.higher",
                key(asked.check(player(Set.of()), BAN, ActionTarget.of(ActionTarget.PLAYER_TYPE, "olivia", "olivia"))));
        assertEquals("-", key(asked.check(player(Set.of()), BAN, ActionTarget.of(ActionTarget.PLAYER_TYPE, "Steve", "Steve"))));
    }

    private static Standing standing(boolean operator, String... permissions) {
        Set<String> given = Set.of(permissions);
        return Standing.of(node -> given.contains(node.value()) || given.contains("*"), operator, () -> given);
    }

    @Test
    void theHighestRankCountsAlsoForAnOperator() {
        assertEquals(Standing.MODERATOR, standing(false, "uarank.helper", "uarank.moderator"));
        assertEquals(Standing.OWNER, standing(false, "uarank.owner"));
        assertEquals(Standing.NONE, standing(false, "universaladmin.moderation.ban"));
        assertEquals(Standing.OPERATOR, standing(true));
        assertEquals(Standing.MODERATOR, standing(true, "uarank.moderator"));
    }

    /** Every rank at once is none - but an owner who has it can still say that they are the owner. */
    @Test
    void everyPermissionIsNoRankButARankNextToItCounts() {
        assertEquals(Standing.ALL_PERMISSIONS, standing(false, "*"));
        assertEquals(Standing.OPERATOR, standing(true, "*"));
        assertEquals(Standing.OWNER, standing(false, "*", "uarank.owner"));
        assertEquals(Standing.OWNER, standing(true, "*", "uarank.owner"));
        // Permission plugins that list everything instead of "*".
        assertEquals(Standing.ALL_PERMISSIONS, standing(false, "uarank.helper", "uarank.moderator", "uarank.admin", "uarank.owner",
                "uarank.every-permission"));
    }
}
