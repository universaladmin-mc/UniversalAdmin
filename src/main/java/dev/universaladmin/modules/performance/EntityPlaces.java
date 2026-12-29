package dev.universaladmin.modules.performance;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.bukkit.entity.EntityType;

/** Where the most entities are, chunk by chunk - a farm that got out of hand is one place, not a number. */
public final class EntityPlaces {

    /** One entity. */
    record Spot(String world, EntityType type, int x, int y, int z, boolean onGround) {
    }

    /**
     * A chunk.
     *
     * @param x     where one of its most frequent kind stands - on the ground, if any does
     * @param types what there is, the most first
     */
    public record Place(String world, int x, int y, int z, int count, List<EntityTypeCount> types) {
    }

    private record Chunk(String world, int x, int z) {
    }

    private EntityPlaces() {
    }

    /** The {@code limit} chunks with the most of {@code spots}, the fullest first. */
    static List<Place> most(List<Spot> spots, int limit) {
        Map<Chunk, Integer> counts = new HashMap<>();
        for (Spot spot : spots) {
            counts.merge(chunk(spot), 1, Integer::sum);
        }
        List<Chunk> fullest = counts.entrySet().stream()
                .sorted(Map.Entry.<Chunk, Integer>comparingByValue().reversed()
                        .thenComparing(entry -> entry.getKey().world())
                        .thenComparing(entry -> entry.getKey().x()).thenComparing(entry -> entry.getKey().z()))
                .limit(limit).map(Map.Entry::getKey).toList();
        Map<Chunk, List<Spot>> inside = new HashMap<>();
        fullest.forEach(chunk -> inside.put(chunk, new ArrayList<>()));
        for (Spot spot : spots) {
            List<Spot> there = inside.get(chunk(spot));
            if (there != null) {
                there.add(spot);
            }
        }
        return fullest.stream().map(chunk -> place(inside.get(chunk))).toList();
    }

    private static Place place(List<Spot> spots) {
        Map<EntityType, Integer> counts = new EnumMap<>(EntityType.class);
        spots.forEach(spot -> counts.merge(spot.type(), 1, Integer::sum));
        List<EntityTypeCount> types = counts.entrySet().stream().map(entry -> new EntityTypeCount(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingInt(EntityTypeCount::count).reversed()).toList();
        Spot there = spots.stream().filter(spot -> spot.type() == types.getFirst().type())
                .min(Comparator.comparing(spot -> !spot.onGround())).orElseThrow();
        return new Place(there.world(), there.x(), there.y(), there.z(), spots.size(), types);
    }

    private static Chunk chunk(Spot spot) {
        return new Chunk(spot.world(), spot.x() >> 4, spot.z() >> 4);
    }
}
