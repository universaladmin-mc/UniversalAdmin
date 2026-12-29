package dev.universaladmin.modules.schedule;

import java.time.Duration;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import org.bukkit.Difficulty;

/** What a task does when it is due. Pure data - {@link TaskOperations} carries it out. */
public sealed interface TaskAction {

    TaskKind kind();

    /**
     * How long before the planned time the run begins: the longest warning.
     * The restart itself, or the removal, then happens at the planned time.
     */
    default Duration lead() {
        return Duration.ZERO;
    }

    enum Channel {
        CHAT, TITLE, ACTIONBAR
    }

    enum Order {
        IN_TURN, RANDOM
    }

    /**
     * Only things that come back by themselves: nobody looks at what is about
     * to go, so animals, boats, minecarts and holograms are no choice here.
     */
    enum EntityGroup {
        /** Dropped items. */
        ITEMS,
        /** Items, experience orbs and arrows. */
        DROPS,
        /** Monsters that spawn again. */
        HOSTILE,
        /** {@link #DROPS} and {@link #HOSTILE}. */
        BOTH
    }

    enum Weather {
        CLEAR, RAIN, THUNDER
    }

    /**
     * One of {@code texts} (MiniMessage) to every player on this server.
     *
     * @param minPlayers with fewer players online the run is skipped (it always is with nobody online)
     * @param sound      a sound key such as {@code block.note_block.bell}, or {@code null}
     */
    record Announcement(Channel channel, List<String> texts, Order order, int minPlayers, String sound) implements TaskAction {

        public Announcement {
            texts = List.copyOf(texts);
        }

        @Override
        public TaskKind kind() {
            return TaskKind.ANNOUNCEMENT;
        }
    }

    /**
     * A restart (or stop) at the planned time.
     *
     * @param warnings seconds before it at which players are warned, longest first
     */
    record Shutdown(boolean restart, List<Integer> warnings) implements TaskAction {

        public Shutdown {
            warnings = warnings.stream().distinct().sorted(Comparator.reverseOrder()).toList();
        }

        @Override
        public TaskKind kind() {
            return restart ? TaskKind.RESTART : TaskKind.STOP;
        }

        @Override
        public Duration lead() {
            return warnings.isEmpty() ? Duration.ZERO : Duration.ofSeconds(warnings.getFirst());
        }
    }

    /** @param reason shown to players who cannot join; may be {@code null} */
    record Maintenance(boolean on, boolean kick, String reason) implements TaskAction {

        @Override
        public TaskKind kind() {
            return TaskKind.MAINTENANCE;
        }
    }

    record ClearChat() implements TaskAction {

        @Override
        public TaskKind kind() {
            return TaskKind.CLEAR_CHAT;
        }
    }

    /**
     * @param world       a world name, or {@code null} for all worlds
     * @param warnSeconds how long before it players are told; {@code 0}: not at all
     */
    record ClearEntities(EntityGroup group, String world, int warnSeconds) implements TaskAction {

        public ClearEntities {
            Objects.requireNonNull(group, "group");
        }

        @Override
        public TaskKind kind() {
            return TaskKind.CLEAR_ENTITIES;
        }

        @Override
        public Duration lead() {
            return Duration.ofSeconds(warnSeconds);
        }
    }

    /**
     * World settings; what is {@code null} stays as it is.
     *
     * @param world a world name, or {@code null} for all worlds
     */
    record WorldSettings(String world, Long time, Weather weather, Difficulty difficulty) implements TaskAction {

        @Override
        public TaskKind kind() {
            return TaskKind.WORLD;
        }
    }

    /** Console commands, run in order, without a leading slash. */
    record Commands(List<String> commands) implements TaskAction {

        public Commands {
            commands = List.copyOf(commands);
        }

        @Override
        public TaskKind kind() {
            return TaskKind.COMMANDS;
        }
    }
}
