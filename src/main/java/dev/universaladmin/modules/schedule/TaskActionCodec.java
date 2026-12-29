package dev.universaladmin.modules.schedule;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.bukkit.Difficulty;

/** The options of a {@link TaskAction} as the JSON object {@code ua_schedule_tasks.action_data} holds. */
public final class TaskActionCodec {

    private static final Gson GSON = new Gson();

    private TaskActionCodec() {
    }

    public static String encode(TaskAction action) {
        JsonObject json = new JsonObject();
        switch (action) {
            case TaskAction.Announcement announcement -> {
                put(json, "channel", announcement.channel());
                json.add("texts", array(announcement.texts()));
                put(json, "order", announcement.order());
                json.addProperty("min-players", announcement.minPlayers());
                json.addProperty("sound", announcement.sound());
            }
            case TaskAction.Shutdown shutdown -> {
                JsonArray warnings = new JsonArray();
                shutdown.warnings().forEach(warnings::add);
                json.add("warnings", warnings);
            }
            case TaskAction.Maintenance maintenance -> {
                json.addProperty("on", maintenance.on());
                json.addProperty("kick", maintenance.kick());
                json.addProperty("reason", maintenance.reason());
            }
            case TaskAction.ClearChat ignored -> {
            }
            case TaskAction.ClearEntities clear -> {
                put(json, "group", clear.group());
                json.addProperty("world", clear.world());
                json.addProperty("warn-seconds", clear.warnSeconds());
            }
            case TaskAction.WorldSettings world -> {
                json.addProperty("world", world.world());
                json.addProperty("time", world.time());
                put(json, "weather", world.weather());
                put(json, "difficulty", world.difficulty());
            }
            case TaskAction.Commands commands -> json.add("commands", array(commands.commands()));
        }
        return GSON.toJson(json);
    }

    /** @throws IllegalArgumentException if {@code data} does not describe a {@code kind} */
    public static TaskAction decode(TaskKind kind, String data) {
        try {
            JsonObject json = JsonParser.parseString(data).getAsJsonObject();
            return switch (kind) {
                case ANNOUNCEMENT -> new TaskAction.Announcement(
                        constant(TaskAction.Channel.class, json, "channel", TaskAction.Channel.CHAT),
                        strings(json, "texts"),
                        constant(TaskAction.Order.class, json, "order", TaskAction.Order.IN_TURN),
                        json.has("min-players") ? json.get("min-players").getAsInt() : 1,
                        string(json, "sound"));
                case RESTART, STOP -> {
                    List<Integer> warnings = new ArrayList<>();
                    json.getAsJsonArray("warnings").forEach(element -> warnings.add(element.getAsInt()));
                    yield new TaskAction.Shutdown(kind == TaskKind.RESTART, warnings);
                }
                case MAINTENANCE -> new TaskAction.Maintenance(
                        json.get("on").getAsBoolean(), json.get("kick").getAsBoolean(), string(json, "reason"));
                case CLEAR_CHAT -> new TaskAction.ClearChat();
                case CLEAR_ENTITIES -> new TaskAction.ClearEntities(
                        constant(TaskAction.EntityGroup.class, json, "group", TaskAction.EntityGroup.ITEMS),
                        string(json, "world"), json.get("warn-seconds").getAsInt());
                case WORLD -> new TaskAction.WorldSettings(string(json, "world"),
                        present(json, "time") ? json.get("time").getAsLong() : null,
                        constant(TaskAction.Weather.class, json, "weather", null),
                        constant(Difficulty.class, json, "difficulty", null));
                case COMMANDS -> new TaskAction.Commands(strings(json, "commands"));
            };
        } catch (JsonParseException | IllegalStateException | ClassCastException | NullPointerException | NumberFormatException e) {
            throw new IllegalArgumentException("Not the options of a " + kind.id() + " task: " + data, e);
        }
    }

    private static void put(JsonObject json, String key, Enum<?> value) {
        json.addProperty(key, value == null ? null : value.name().toLowerCase(Locale.ROOT));
    }

    private static JsonArray array(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    private static boolean present(JsonObject json, String key) {
        return json.has(key) && !json.get(key).isJsonNull();
    }

    private static String string(JsonObject json, String key) {
        return present(json, key) ? json.get(key).getAsString() : null;
    }

    private static List<String> strings(JsonObject json, String key) {
        List<String> values = new ArrayList<>();
        for (JsonElement element : json.getAsJsonArray(key)) {
            values.add(element.getAsString());
        }
        return values;
    }

    private static <E extends Enum<E>> E constant(Class<E> type, JsonObject json, String key, E missing) {
        return present(json, key) ? Enum.valueOf(type, json.get(key).getAsString().toUpperCase(Locale.ROOT)) : missing;
    }
}
