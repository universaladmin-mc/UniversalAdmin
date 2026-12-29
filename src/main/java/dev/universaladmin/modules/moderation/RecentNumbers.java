package dev.universaladmin.modules.moderation;

import dev.universaladmin.action.ActionEvent;
import dev.universaladmin.action.ActionEventListener;
import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.NavigableSet;
import java.util.concurrent.ConcurrentSkipListSet;

/**
 * The newest punishment numbers, for tab completion: kept in memory, because
 * that asks with every key pressed and there can be thousands. Filled once
 * at the start, then by what happens here and on the other servers.
 */
public final class RecentNumbers implements ActionEventListener {

    /** As many as somebody looks through. */
    static final int SIZE = 10;

    private final NavigableSet<Long> newest = new ConcurrentSkipListSet<>(Comparator.reverseOrder());

    void add(long number) {
        if (number > 0) {
            newest.add(number);
            while (newest.size() > SIZE) {
                newest.pollLast();
            }
        }
    }

    void addAll(Collection<Long> numbers) {
        numbers.forEach(this::add);
    }

    @Override
    public void onActionEvent(ActionEvent event) {
        if (event instanceof ActionEvent.Executed<?, ?> executed) {
            PunishmentNumbers.in(executed.result().value()).forEach(punishment -> add(punishment.id()));
        }
    }

    /** Newest first. */
    public List<String> newest() {
        return newest.stream().map(String::valueOf).toList();
    }
}
