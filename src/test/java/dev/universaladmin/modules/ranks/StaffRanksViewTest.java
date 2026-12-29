package dev.universaladmin.modules.ranks;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.status.StaffRanks;
import dev.universaladmin.status.StaffRanks.Rank;
import java.time.Clock;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.logging.Logger;
import org.junit.jupiter.api.Test;

/** What extensions are told: the ranks, and nothing about operators. */
class StaffRanksViewTest {

    private static final Instant NOW = Instant.parse("2026-12-29T12:00:00Z");

    private final UUID mia = UUID.randomUUID();
    private final UUID tom = UUID.randomUUID();
    private final UUID boss = UUID.randomUUID();
    private final FakeServer server = new FakeServer("lobby");

    private StaffRanks ranks(StaffRecord... records) {
        StaffRepository repository = mock(StaffRepository.class);
        when(repository.findAll()).thenReturn(CompletableFuture.completedFuture(List.of(records)));
        StaffDirectory staff = new StaffDirectory(repository, server, server.network, Clock.systemUTC(), Logger.getAnonymousLogger());
        staff.load();
        return new StaffRanksView(staff);
    }

    private static StaffRecord on(String server, UUID player, String name, Standing standing) {
        return new StaffRecord(player, server, name, standing, NOW, NOW);
    }

    @Test
    void theHighestRankOnAnyServerCounts() {
        StaffRanks ranks = ranks(on("lobby", mia, "Mia", Standing.HELPER), on("survival", mia, "Mia", Standing.MODERATOR),
                on("lobby", tom, "Tom", Standing.OWNER));

        assertEquals(Optional.of(Rank.MODERATOR), ranks.rank(mia));
        assertEquals(List.of("Tom", "Mia"), ranks.members().stream().map(StaffRanks.Member::name).toList());
        assertEquals(Optional.empty(), ranks.rank(UUID.randomUUID()));
    }

    @Test
    void operatorsHaveNoneUnlessTheyWereGivenOne() {
        server.operators.put(boss, "Boss");
        StaffRanks ranks = ranks(on("lobby", boss, "Boss", Standing.OPERATOR), on("survival", tom, "Tom", Standing.ALL_PERMISSIONS),
                on("lobby", tom, "Tom", Standing.ADMIN));

        assertEquals(Optional.empty(), ranks.rank(boss));
        assertEquals(Optional.of(Rank.ADMIN), ranks.rank(tom));
        assertEquals(1, ranks.members().size());
    }

    @Test
    void everyRankHasANameInBothLanguagesAndIsOneOfOurs() {
        for (String language : List.of("en_US", "de_DE")) {
            MessageService messages = RealMessages.load(language);
            for (Rank rank : Rank.values()) {
                assertTrue(messages.has(rank.label()), rank.id());
            }
        }
        assertEquals(StaffRank.values().length, Rank.values().length);
        for (StaffRank rank : StaffRank.values()) {
            assertEquals(rank.standing().name(), Rank.valueOf(rank.name()).name());
        }
    }
}
