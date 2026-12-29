package dev.universaladmin.modules.chat.protection.detect;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Finds any number of short strings in a text at once (Aho-Corasick): one
 * step per character, whether there are ten of them or ten thousand.
 * Immutable.
 */
final class LiteralSearch {

    /** Called for every string found: its position in the list, and where it ends. Returns whether to go on. */
    interface Hits {
        boolean at(int literal, int end);
    }

    private static final int NONE = -1;

    /** The trie: {@code node << 16 | character} to the next node, in a hash table with open addressing. */
    private final long[] edges;
    private final int[] targets;
    /** Where to go on if a node has no edge for a character. */
    private final int[] fallback;
    /** The next node on the way back that ends a string, or 0. */
    private final int[] shorter;
    /** The strings that end at each node, or {@code null}. */
    private final int[][] ending;

    LiteralSearch(List<String> literals) {
        Map<Long, Integer> trie = new HashMap<>();
        List<List<Integer>> ends = new ArrayList<>();
        ends.add(new ArrayList<>());
        List<Long> order = new ArrayList<>();
        for (int literal = 0; literal < literals.size(); literal++) {
            int node = 0;
            for (char c : literals.get(literal).toCharArray()) {
                long edge = edge(node, c);
                Integer next = trie.get(edge);
                if (next == null) {
                    next = ends.size();
                    ends.add(new ArrayList<>());
                    trie.put(edge, next);
                    order.add(edge);
                }
                node = next;
            }
            ends.get(node).add(literal);
        }
        int size = Integer.highestOneBit(Math.max(4, trie.size() * 2)) * 2;
        this.edges = new long[size];
        this.targets = new int[size];
        trie.forEach(this::put);
        this.ending = new int[ends.size()][];
        for (int node = 0; node < ending.length; node++) {
            ending[node] = ends.get(node).isEmpty() ? null : ends.get(node).stream().mapToInt(Integer::intValue).toArray();
        }
        this.fallback = new int[ends.size()];
        this.shorter = new int[ends.size()];
        connect(order);
    }

    /** Breadth first: the way back of a node is known before those of its children are needed. */
    private void connect(List<Long> edgesInOrder) {
        List<List<Long>> children = new ArrayList<>();
        for (int i = 0; i < fallback.length; i++) {
            children.add(new ArrayList<>(2));
        }
        for (long edge : edgesInOrder) {
            children.get((int) (edge >>> 16)).add(edge);
        }
        List<Integer> queue = new ArrayList<>(List.of(0));
        for (int i = 0; i < queue.size(); i++) {
            int node = queue.get(i);
            for (long edge : children.get(node)) {
                char c = (char) edge;
                int child = next(node, c);
                fallback[child] = node == 0 ? 0 : step(fallback[node], c);
                shorter[child] = ending[fallback[child]] != null ? fallback[child] : shorter[fallback[child]];
                queue.add(child);
            }
        }
    }

    void find(String text, Hits hits) {
        int node = 0;
        for (int i = 0; i < text.length(); i++) {
            node = step(node, text.charAt(i));
            for (int end = ending[node] != null ? node : shorter[node]; end != 0; end = shorter[end]) {
                for (int literal : ending[end]) {
                    if (!hits.at(literal, i + 1)) {
                        return;
                    }
                }
            }
        }
    }

    private int step(int from, char c) {
        int node = from;
        int next = next(node, c);
        while (next == NONE && node != 0) {
            node = fallback[node];
            next = next(node, c);
        }
        return next == NONE ? 0 : next;
    }

    private static long edge(int node, char c) {
        return (long) node << 16 | c;
    }

    /** One more than the edge is stored, so that 0 is an empty place. */
    private void put(long edge, int target) {
        int place = place(edge);
        while (edges[place] != 0) {
            place = place + 1 & edges.length - 1;
        }
        edges[place] = edge + 1;
        targets[place] = target;
    }

    private int next(int node, char c) {
        long edge = edge(node, c);
        for (int place = place(edge); edges[place] != 0; place = place + 1 & edges.length - 1) {
            if (edges[place] == edge + 1) {
                return targets[place];
            }
        }
        return NONE;
    }

    private int place(long edge) {
        return (int) (edge * 0x9E3779B97F4A7C15L >>> 40) & edges.length - 1;
    }
}
