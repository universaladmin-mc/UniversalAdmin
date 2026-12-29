package dev.universaladmin.modules.reports;

import java.util.Map;

/**
 * How many reports there are about somebody, or by somebody.
 *
 * @param all       every report ever, closed ones included
 * @param open      not closed yet, whether or not somebody is on it
 * @param confirmed closed as resolved - what the report said was true
 */
public record ReportTally(int all, int open, int confirmed) {

    static ReportTally of(Map<ReportStatus, Integer> counts) {
        return new ReportTally(counts.values().stream().mapToInt(Integer::intValue).sum(),
                counts.entrySet().stream().filter(entry -> entry.getKey().isOpen()).mapToInt(Map.Entry::getValue).sum(),
                counts.getOrDefault(ReportStatus.RESOLVED, 0));
    }
}
