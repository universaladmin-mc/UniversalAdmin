package dev.universaladmin.modules.chat.protection;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.mock;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.modules.chat.protection.detect.BlockedWords;
import dev.universaladmin.modules.chat.protection.detect.WordEntry;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** The answer of /admin filter test and of "Try a text" in the menu. */
class TextTrialTest {

    private final ProtectionFixture fixture = new ProtectionFixture();
    private final TextTrial trial = new TextTrial(
            new ChatProtection(fixture.settings, () -> BlockedWords.of(Stream.of("badword").map(WordEntry::parse).toList()), fixture.clock),
            new ProtectionTexts(RealMessages.load("en_US"), fixture.settings, mock(BlockedWordsFile.class)), RealMessages.load("en_US"));

    private List<String> keys(String text) {
        return trial.of(text, Set.of()).stream().map(line -> line.key().replace("commands.filter.", "")).toList();
    }

    @Test
    void saysThatNothingHappensToAnOrdinaryText() {
        assertEquals(List.of("test-nothing", "test-history"), keys("hello there"));
    }

    @Test
    void saysWhatEachRuleDoesAndWhatIsSentInstead() {
        assertEquals(List.of("test", "test-hit", "test-result", "test-history"), keys("you badword"));
        assertEquals(List.of("you *******"), trial.of("you badword", Set.of()).get(2).args());
    }

    @Test
    void saysWhatIsSwitchedOff() {
        fixture.with("words.enabled", false);
        assertEquals(List.of("test", "test-hit-off", "test-history"), keys("you badword"));

        fixture.with("enabled", false);
        assertEquals(List.of("test", "test-hit", "test-off", "test-history"), keys("join example.com"));
    }
}
