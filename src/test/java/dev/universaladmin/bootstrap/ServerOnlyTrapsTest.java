package dev.universaladmin.bootstrap;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** Calls that work in every test and fail on a real server. */
class ServerOnlyTrapsTest {

    /** Java 21 looks the algorithm up through a service loader that sees nothing from inside Paper: the module does not start. */
    @Test
    void nobodyAsksForTheDefaultRandomGenerator() throws IOException {
        try (Stream<Path> files = Stream.concat(Files.walk(Path.of("src/main/java")), Files.walk(Path.of("api/src/main/java")))) {
            List<Path> found = files.filter(file -> file.toString().endsWith(".java")).filter(ServerOnlyTrapsTest::asksForIt).toList();
            assertEquals(List.of(), found, "use new Random() instead");
        }
    }

    private static boolean asksForIt(Path file) {
        try (Stream<String> lines = Files.lines(file)) {
            return lines.anyMatch(line -> line.contains("RandomGenerator.getDefault()") && !line.strip().startsWith("*"));
        } catch (IOException e) {
            throw new IllegalStateException(e);
        }
    }
}
