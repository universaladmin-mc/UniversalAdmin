package dev.universaladmin.modules.ranks;

import dev.universaladmin.status.StaffRanks;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/** The {@link StaffDirectory} as other modules and extensions may see it: the ranks, nothing about operators. */
final class StaffRanksView implements StaffRanks {

    private final StaffDirectory staff;

    StaffRanksView(StaffDirectory staff) {
        this.staff = staff;
    }

    @Override
    public Optional<Rank> rank(UUID playerId) {
        return rankOf(staff.recorded(playerId));
    }

    @Override
    public List<Member> members() {
        return staff.members().stream()
                .flatMap(member -> rankOf(member.standing()).map(rank -> new Member(member.playerId(), member.name(), rank)).stream())
                .toList();
    }

    private static Optional<Rank> rankOf(Standing standing) {
        return standing.ranked() ? Optional.of(Rank.valueOf(standing.name())) : Optional.empty();
    }
}
