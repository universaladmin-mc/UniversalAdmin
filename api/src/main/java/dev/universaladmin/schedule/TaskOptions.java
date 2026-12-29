package dev.universaladmin.schedule;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * What was entered for a task, by the keys of its form - also how it is
 * stored. Everything is text; the getters read it as something else and
 * never fail.
 *
 * @since 2.4
 */
public record TaskOptions(Map<String, String> values) {

    public static final TaskOptions NONE = new TaskOptions(Map.of());

    public TaskOptions {
        values = Collections.unmodifiableMap(new TreeMap<>(values));
    }

    /** The same options with {@code value} for {@code key}; {@code null} and {@code ""} remove it. */
    public TaskOptions with(String key, Object value) {
        Map<String, String> changed = new TreeMap<>(values);
        String text = value == null ? "" : value.toString();
        if (text.isEmpty()) {
            changed.remove(key);
        } else {
            changed.put(key, text);
        }
        return new TaskOptions(changed);
    }

    /** {@code ""} if there is none. */
    public String text(String key) {
        return values.getOrDefault(key, "");
    }

    /** {@code otherwise} if there is none or it is no whole number. */
    public int number(String key, int otherwise) {
        try {
            return Integer.parseInt(text(key));
        } catch (NumberFormatException e) {
            return otherwise;
        }
    }

    /** Whether it is {@code true}. */
    public boolean flag(String key) {
        return Boolean.parseBoolean(text(key));
    }

    /** The lines that say something, without spaces around them. */
    public List<String> lines(String key) {
        return text(key).lines().map(String::trim).filter(line -> !line.isEmpty()).toList();
    }
}
