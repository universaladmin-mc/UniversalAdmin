package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** A part of a message: the characters from {@code start} (inclusive) to {@code end} (exclusive). */
public record Span(int start, int end) {

    public Span {
        if (start < 0 || end < start) {
            throw new IllegalArgumentException("Invalid span " + start + ".." + end);
        }
    }

    public String of(String text) {
        return text.substring(start, end);
    }

    public int length() {
        return end - start;
    }

    /** {@code spans} in order, with overlapping and touching ones joined. */
    public static List<Span> merged(List<Span> spans) {
        if (spans.size() < 2) {
            return List.copyOf(spans);
        }
        List<Span> sorted = new ArrayList<>(spans);
        sorted.sort(Comparator.comparingInt(Span::start));
        List<Span> merged = new ArrayList<>();
        Span current = sorted.getFirst();
        for (Span next : sorted.subList(1, sorted.size())) {
            if (next.start() <= current.end()) {
                current = new Span(current.start(), Math.max(current.end(), next.end()));
            } else {
                merged.add(current);
                current = next;
            }
        }
        merged.add(current);
        return List.copyOf(merged);
    }
}
