package dev.universaladmin.modules.schedule;

import com.google.gson.Gson;
import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.schedule.TaskOutcome;
import java.lang.reflect.Type;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Outcomes as JSON, for the database and for other servers: the text key and
 * its values, so everyone reads them in their own language. What cannot be
 * read is left out - only a line about the past is lost.
 */
public final class Outcomes {

    private static final Gson GSON = new Gson();
    private static final Type PARTS = new TypeToken<List<String>>() { }.getType();
    private static final Type RUNS = new TypeToken<List<List<String>>>() { }.getType();

    private Outcomes() {
    }

    /** Without the status. */
    public static String encode(TaskOutcome outcome) {
        return GSON.toJson(parts(outcome));
    }

    public static Optional<TaskOutcome> decode(String status, String json) {
        if (status == null || json == null) {
            return Optional.empty();
        }
        try {
            return Optional.of(outcome(status, GSON.fromJson(json, PARTS)));
        } catch (RuntimeException e) {
            return Optional.empty();
        }
    }

    public static String encodeRuns(List<PastRun> runs) {
        return GSON.toJson(runs.stream().map(run -> {
            List<String> parts = new ArrayList<>(List.of(String.valueOf(run.at().toEpochMilli()), run.outcome().status().id()));
            parts.addAll(parts(run.outcome()));
            return parts;
        }).toList());
    }

    public static List<PastRun> decodeRuns(String json) {
        if (json == null) {
            return List.of();
        }
        List<List<String>> stored;
        try {
            stored = GSON.fromJson(json, RUNS);
        } catch (JsonParseException e) {
            return List.of();
        }
        List<PastRun> runs = new ArrayList<>();
        for (List<String> parts : stored == null ? List.<List<String>>of() : stored) {
            try {
                runs.add(new PastRun(Instant.ofEpochMilli(Long.parseLong(parts.getFirst())),
                        outcome(parts.get(1), parts.subList(2, parts.size()))));
            } catch (RuntimeException e) {
                // The others can still be shown.
            }
        }
        return List.copyOf(runs);
    }

    private static List<String> parts(TaskOutcome outcome) {
        List<String> parts = new ArrayList<>(List.of(outcome.key().value()));
        parts.addAll(outcome.args());
        return parts;
    }

    private static TaskOutcome outcome(String status, List<String> parts) {
        return new TaskOutcome(TaskOutcome.Status.valueOf(status.toUpperCase(Locale.ROOT)),
                MessageKey.of(parts.getFirst()), parts.subList(1, parts.size()));
    }
}
