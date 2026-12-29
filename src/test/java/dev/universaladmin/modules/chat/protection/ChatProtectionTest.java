package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.universaladmin.modules.chat.protection.ChatProtection.Message;
import dev.universaladmin.modules.chat.protection.ChatProtection.Verdict;
import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.Effort;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.time.Duration;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The rules together, with the settings a fresh server has unless a test says otherwise. */
class ChatProtectionTest {

    private static final UUID PLAYER = UUID.randomUUID();
    private static final Set<String> NAMES = Set.of("notch", "xxdragonxx");

    private final ProtectionFixture fixture = new ProtectionFixture();
    private final ChatProtection protection = new ChatProtection(fixture.settings,
            () -> BlockedWords.of(Stream.of("badword", "idiot*").map(WordEntry::parse).toList()), fixture.clock);

    private Verdict say(String text) {
        return say(PLAYER, text, Surface.CHAT, Set.of());
    }

    private Verdict say(UUID player, String text, Surface surface, Set<ProtectionRule> exempt) {
        return protection.check(new Message(player, text, surface, exempt, NAMES));
    }

    private static List<ProtectionRule> rules(Verdict verdict) {
        return verdict.hits().stream().map(ChatProtection.Hit::rule).toList();
    }

    @Test
    void leavesAnOrdinaryConversationAlone() {
        for (String text : List.of("hi", "hey, anyone up for the nether?", "gg", "gg", "gg", "ok.dann bis gleich", "LOL",
                "Notch hat 3.5 Herzen", "wait, version 1.21.11 is out?", "nooo way!!!")) {
            Verdict verdict = say(text);
            assertEquals(List.of(), verdict.hits(), text);
            assertEquals(text, verdict.text());
            assertFalse(verdict.blocked());
            assertFalse(verdict.changed());
            fixture.clock.pass(Duration.ofSeconds(3));
        }
    }

    @Test
    void blocksAdvertisingAndNamesTheAddress() {
        Verdict verdict = say("join play.other-server . net now");

        assertTrue(verdict.blocked());
        assertEquals(ProtectionRule.ADVERTISING, verdict.blockedBy().rule());
        assertTrue(verdict.blockedBy().detail().contains("other-server"), verdict.blockedBy().detail());
    }

    @Test
    void anOwnDomainIsAllowedAsSoonAsItIsInTheSettings() {
        assertTrue(say("vote on vote.myserver.net").blocked());

        fixture.with("advertising.allowed", List.of("myserver.net"));

        assertFalse(say("vote on vote.myserver.net").blocked());
        assertTrue(say("vote on vote.myserver.net.evil.com").blocked());
    }

    @Test
    void severalRulesCanChangeTheSameMessage() {
        Verdict verdict = say("YOU ARE A BADWORD AND THAT IS SOOOOOOOOOOO TRUE");

        assertEquals(List.of(ProtectionRule.WORDS, ProtectionRule.STRETCHED, ProtectionRule.CAPS), rules(verdict));
        assertEquals("you are a ******* and that is sooooo true", verdict.text().toLowerCase(Locale.ROOT));
        assertFalse(verdict.text().contains("AND"), verdict.text());
        assertFalse(verdict.blocked());
        assertTrue(verdict.changed());
    }

    /** The stars are ours, not the player's: seven of them are no stretched letter. */
    @Test
    void starsAreNotAViolationOfTheNextRule() {
        Verdict verdict = say("you badword");

        assertEquals(List.of(ProtectionRule.WORDS), rules(verdict));
        assertEquals("you *******", verdict.text());
        assertEquals(List.of(ProtectionRule.STRETCHED), rules(say("wow *************")));
    }

    @Test
    void aBlockedMessageKeepsItsTextForStaff() {
        fixture.with("words.reaction", "block");

        Verdict verdict = say("you badword");

        assertTrue(verdict.blocked());
        assertEquals("you badword", verdict.text());
        assertEquals("badword", verdict.blockedBy().detail());
    }

    @Test
    void allowOnlyTakesNote() {
        fixture.with("words.reaction", "allow");

        Verdict verdict = say("you badword");

        assertEquals(List.of(ProtectionRule.WORDS), rules(verdict));
        assertEquals("you badword", verdict.text());
        assertFalse(verdict.blocked());
        assertFalse(verdict.changed());
    }

    @Test
    void theSameMessageAgainAndAgainIsBlockedUntilSomeTimeHasPassed() {
        assertFalse(say("selling diamonds at spawn").blocked());
        fixture.clock.pass(Duration.ofSeconds(6));
        assertFalse(say("Selling diamonds at spawn!!").blocked());
        fixture.clock.pass(Duration.ofSeconds(6));

        assertFalse(say("selling diamonds at spawn").blocked());
        Verdict fourth = say("selling diamonds at the spawn");
        assertTrue(fourth.blocked());
        assertEquals(ProtectionRule.REPEAT, fourth.blockedBy().rule());
        assertFalse(say("who wants to go mining").blocked());
        assertFalse(say(UUID.randomUUID(), "selling diamonds at spawn", Surface.CHAT, Set.of()).blocked());

        fixture.clock.pass(Duration.ofSeconds(46));
        assertFalse(say("selling diamonds at spawn").blocked());
    }

    @Test
    void floodingIsBlockedAndEndsWithThePause() {
        for (String text : List.of("hello everyone", "how is it going", "who needs iron", "my farm is done", "come and look")) {
            assertFalse(say(text).blocked());
        }

        Verdict sixth = say("completely different");
        assertTrue(sixth.blocked());
        assertEquals(ProtectionRule.FLOOD, sixth.blockedBy().rule());
        // Trying again does not make it longer: only what was sent counts.
        fixture.clock.pass(Duration.ofSeconds(3));
        assertTrue(say("and now").blocked());
        fixture.clock.pass(Duration.ofMillis(2100));
        assertFalse(say("and now").blocked());
    }

    @Test
    void messagesInChatAndByCommandCountTogether() {
        say("come to my base please");
        say(PLAYER, "come to my base please", Surface.COMMAND, Set.of());
        say(PLAYER, "come to my base please", Surface.COMMAND, Set.of());

        assertTrue(say("come to my base please").blocked());
    }

    @Test
    void privateMessagesAreOnlyComparedWithThoseToTheSamePlayer() {
        for (String friend : List.of("alex", "steve", "max", "kim", "")) {
            for (int i = 0; i < 3; i++) {
                assertFalse(to(friend, "happy new year").blocked(), friend + " " + i);
                fixture.clock.pass(Duration.ofSeconds(2));
            }
        }
        assertEquals(ProtectionRule.REPEAT, to("alex", "happy new year!").blockedBy().rule());
        assertEquals(ProtectionRule.REPEAT, to("", "Happy new year").blockedBy().rule());
    }

    /** What people say several times in a row without annoying anybody. */
    @Test
    void anOrdinaryConversationMayRepeatItself() {
        for (List<String> talk : List.of(List.of("willkommen", "willkommen", "willkommen"), List.of("hallo", "hallo", "hallo"),
                List.of("danke", "danke", "danke"), List.of("lets go", "lets go", "lets go"), List.of("hahaha", "hahaha", "hahaha"),
                List.of("bin bei 100 64 200", "bin bei 150 64 200", "bin bei 150 64 300", "bin bei 150 64 350", "bin bei 150 64 400"),
                List.of("verkaufe 10 dias", "verkaufe 20 dias", "verkaufe 30 dias", "verkaufe 40 dias"),
                List.of("Frage 1 richtig", "Frage 2 richtig", "Frage 3 richtig", "Frage 4 richtig", "Frage 5 richtig"),
                List.of("stimmt", "stimmt", "ja stimmt", "stimmt"), List.of("haha", "haha", "haha", "haha", "haha", "haha"))) {
            UUID player = UUID.randomUUID();
            for (String text : talk) {
                assertFalse(say(player, text, Surface.CHAT, Set.of()).blocked(), text + " of " + talk);
                fixture.clock.pass(Duration.ofSeconds(4));
            }
        }
    }

    /** Somebody who welcomes everybody, and thanks everybody, is no spammer - up to a point. */
    @Test
    void thanksAndGreetingsMayBeRepeatedMoreOften() {
        for (List<String> talk : List.of(List.of("welcome", "Welcome!", "welcome", "WELCOME", "welcomeee", "welcome", "welcome", "welcome", "welcome"),
                List.of("danke", "danke dir", "danke", "danke", "danke"),
                List.of("Dankeschön", "dankeschoen", "danke schön", "dankeschön!!", "dankeschön"),
                List.of("willkommen", "wilkommen", "willkommen", "willkommen", "willkommen :)"))) {
            UUID player = UUID.randomUUID();
            for (String text : talk) {
                assertFalse(say(player, text, Surface.CHAT, Set.of()).blocked(), text + " of " + talk);
                fixture.clock.pass(Duration.ofSeconds(3));
            }
        }
        for (int i = 0; i < 9; i++) {
            assertFalse(say("welcome").blocked());
            fixture.clock.pass(Duration.ofSeconds(2));
        }
        assertEquals(ProtectionRule.REPEAT, say("welcome").blockedBy().rule());

        for (int i = 0; i < 3; i++) {
            assertFalse(say(UUID.nameUUIDFromBytes(new byte[1]), "creeper", Surface.CHAT, Set.of()).blocked());
        }
        assertTrue(say(UUID.nameUUIDFromBytes(new byte[1]), "creeper", Surface.CHAT, Set.of()).blocked(), "anything else as before");
    }

    @Test
    void aCountdownIsNoFlood() {
        for (long pace : List.of(1000L, 700L, 500L)) {
            UUID player = UUID.randomUUID();
            for (String text : List.of("ready?", "10", "9", "8", "7...", "6", "5", "4", "3!", "2", "1", "0", "los")) {
                assertFalse(say(player, text, Surface.CHAT, Set.of()).blocked(), text + " after " + pace);
                fixture.clock.pass(Duration.ofMillis(pace));
            }
        }
    }

    @Test
    void numbersThatDoNotCountDownAreAsManyMessagesAsAnythingElse() {
        for (List<String> numbers : List.of(List.of("5", "5", "5", "5", "5"), List.of("1", "2", "3", "4", "5"),
                List.of("90", "89", "88", "87", "86"), List.of("9", "7", "5", "3", "1"))) {
            UUID player = UUID.randomUUID();
            for (String number : numbers) {
                assertFalse(say(player, number, Surface.CHAT, Set.of()).blocked());
                fixture.clock.pass(Duration.ofMillis(600));
            }
            assertTrue(say(player, "50", Surface.CHAT, Set.of()).blocked(), numbers::toString);
        }
        // Sent by a macro, all at once.
        UUID player = UUID.randomUUID();
        assertEquals(List.of(false, false, false, false, false, true), Stream.of("9", "8", "7", "6", "5", "4")
                .map(number -> say(player, number, Surface.CHAT, Set.of()).blocked()).toList());
    }

    private Verdict to(String recipient, String text) {
        return protection.check(new ChatProtection.Message(PLAYER, text, Surface.COMMAND, recipient, Set.of(), Set.of()));
    }

    @Test
    void whoIsExemptFromARuleStillFollowsTheOthers() {
        Set<ProtectionRule> exempt = EnumSet.of(ProtectionRule.ADVERTISING);

        assertFalse(say(PLAYER, "visit example.com", Surface.CHAT, exempt).blocked());
        assertTrue(say(PLAYER, "visit example.com you badword", Surface.CHAT, exempt).changed());
        assertEquals(List.of(), say(PLAYER, "example.com BADWORD!!!!!!!!!!", Surface.CHAT, EnumSet.allOf(ProtectionRule.class)).hits());
    }

    @Test
    void signsBooksAndItemNamesAreOnlyCheckedForAdvertisingAndWords() {
        for (Surface surface : List.of(Surface.SIGN, Surface.BOOK, Surface.ANVIL)) {
            assertEquals(List.of(), say(PLAYER, "WELCOME TO THE SHOP ----------------", surface, Set.of()).hits());
            assertTrue(say(PLAYER, "example.com", surface, Set.of()).blocked());
            assertEquals("*******", say(PLAYER, "badword", surface, Set.of()).text());
        }
        for (int i = 0; i < 20; i++) {
            assertFalse(say(PLAYER, "Wheat farm entrance", Surface.SIGN, Set.of()).blocked());
        }
        // Writing twenty signs does not count as flooding the chat.
        assertFalse(say("done with the signs").blocked());
    }

    /** Two of them were there, whoever wrote them; the third is new. */
    @Test
    void whatWasWrittenThereBeforeIsNotHeldAgainstThePlayer() {
        String before = "discord.gg/meinserver, badword and badword";

        assertEquals(List.of(), change(before, "badword and badword! discord.gg/meinserver").hits());
        assertEquals(List.of(), change(before, "my new name").hits());
        Verdict third = change(before, "badword badword badword discord.gg/meinserver");
        assertEquals(List.of(ProtectionRule.WORDS), rules(third));
        assertEquals("badword badword ******* discord.gg/meinserver", third.text());
        assertEquals(ProtectionRule.ADVERTISING, change(before, "discord.gg/meinserver discord.gg/another").blockedBy().rule());
        assertTrue(change("play on example", "play on example.com").blocked(), "harmless until now");
    }

    private Verdict change(String before, String after) {
        return protection.check(new Message(PLAYER, after, Surface.ANVIL, Set.of(), NAMES), new TextBefore(List.of(before)), new Effort());
    }

    @Test
    void everyPlaceAndEveryRuleCanBeSwitchedOff() {
        fixture.with("applies-to.signs", false).with("applies-to.commands", false);
        assertFalse(protection.checks(Surface.SIGN));
        assertFalse(say(PLAYER, "example.com", Surface.SIGN, Set.of()).blocked());
        assertFalse(say(PLAYER, "example.com", Surface.COMMAND, Set.of()).blocked());
        assertTrue(say("example.com").blocked());

        fixture.with("advertising.enabled", false);
        assertFalse(say("example.com").blocked());
        assertTrue(say("badword").changed());

        fixture.with("enabled", false);
        assertFalse(protection.checks(Surface.CHAT));
        assertFalse(say("badword").changed());
    }

    @Test
    void namesOfPlayersAreNeverHeldAgainstAMessage() {
        assertEquals(List.of(), say("XXDRAGONXX xXDragonXx hi").hits());
    }

    @Test
    void explainsWhatEachRuleWouldDoWithoutRememberingIt() {
        fixture.with("caps.enabled", false);

        List<ChatProtection.Explanation> explanations = protection.explain("BADWORD ON EXAMPLE.COM NOW", NAMES);

        assertEquals(List.of(ProtectionRule.ADVERTISING, ProtectionRule.WORDS, ProtectionRule.CAPS),
                explanations.stream().map(ChatProtection.Explanation::rule).toList());
        assertFalse(explanations.getLast().enabled());
        assertEquals("******* ON EXAMPLE.COM NOW", explanations.get(1).result());
        for (int i = 0; i < 10; i++) {
            protection.explain("the same text again", NAMES);
        }
        assertFalse(say("the same text again").blocked());
    }

    /** How somebody finds out what it would do before switching it on. */
    @Test
    void explainsTheRulesWhileTheProtectionIsOff() {
        fixture.with("enabled", false);

        List<ChatProtection.Explanation> explanations = protection.explain("join example.com", NAMES);

        assertEquals(List.of(true), explanations.stream().map(ChatProtection.Explanation::enabled).toList());
        assertFalse(protection.enabled());
    }

    /** What docs/user/modules/chat.md and blocked-words.txt promise. */
    @Test
    void theDocumentedExamplesAreTrue() {
        for (String word : List.of("b4dw0rd", "b a d w o r d", "b.a.d.w.o.r.d", "baaadword", "bädword", "b*dword", "BADWORD")) {
            assertEquals(List.of(ProtectionRule.WORDS), found("you " + word + " there"), word);
        }
        for (String address : List.of("example.com", "example . com", "example (dot) com", "example(dot)com", "http://example.unknownending",
                "www.example.unknownending", "85.214.132.117:25565", "discord.gg/abcdef")) {
            assertEquals(List.of(ProtectionRule.ADVERTISING), found("look at " + address), address);
        }
        for (String address : List.of("85.214.132.117", "join 85.214.132.117", "example.uk", "join example.uk", "join example.fun")) {
            assertEquals(List.of(ProtectionRule.ADVERTISING), found(address), address);
        }
        for (String harmless : List.of("ok.dann bis gleich", "3.5 hearts", "1.21.11", "e.g. this", "a badwords collection",
                "das tat weh.au", "where are you from.uk?", "at 100.64.200.70")) {
            assertEquals(List.of(), found(harmless), harmless);
        }
    }

    private List<ProtectionRule> found(String text) {
        return protection.explain(text, NAMES).stream().map(ChatProtection.Explanation::rule).toList();
    }

    @Test
    void sweepingForgetsOldMessagesOnly() {
        say("selling diamonds at spawn");
        say("selling diamonds at spawn");
        say("selling diamonds at spawn");
        protection.sweep();
        assertTrue(say("selling diamonds at spawn").blocked());

        fixture.clock.pass(Duration.ofMinutes(11));
        protection.sweep();
        assertFalse(say("selling diamonds at spawn").blocked());
    }

    /** The check runs for every message on the chat thread; nothing a player can type may hold it up. */
    @Test
    void nastyMessagesTakeNoTime() {
        List<String> nasty = List.of("a".repeat(256), "a.".repeat(128), "a a ".repeat(64), "((dot))".repeat(36), "1.1.".repeat(64),
                "idiot".repeat(51), "i d i o t ".repeat(25), "\u0301".repeat(256), "ß".repeat(256), "A1".repeat(128), "://".repeat(85),
                "\uD83D\uDE00".repeat(128), "\uD83D".repeat(256), "discord . gg / ".repeat(17), "!".repeat(256), "*".repeat(256));
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            for (int round = 0; round < 20; round++) {
                for (String text : nasty) {
                    say(PLAYER, text, Surface.BOOK, Set.of());
                    say(text);
                    fixture.clock.pass(Duration.ofSeconds(2));
                }
            }
        });
    }
}
