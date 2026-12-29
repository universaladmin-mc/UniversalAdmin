package dev.universaladmin.docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;

/** A link in the documentation to a file that was moved or renamed is easily missed. */
class DocumentationLinksTest {

    private static final Pattern LINK = Pattern.compile("]\\(([^)\\s#]+)(#[^)]*)?\\)");

    @Test
    void everyRelativeLinkLeadsToAFile() throws IOException {
        List<Path> pages = new ArrayList<>();
        try (Stream<Path> docs = Files.walk(Path.of("docs")); Stream<Path> top = Files.list(Path.of("."))) {
            Stream.concat(docs, top).filter(path -> path.toString().endsWith(".md")).forEach(pages::add);
        }
        assertTrue(pages.size() > 20, "looked in the wrong folder");
        assertEquals(List.of(), pages.stream().flatMap(DocumentationLinksTest::broken).toList());
    }

    private static Stream<String> broken(Path page) {
        String text;
        try {
            text = Files.readString(page);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
        Path folder = page.toAbsolutePath().getParent();
        return LINK.matcher(text).results().map(link -> link.group(1))
                .filter(target -> !target.matches("(https?|mailto):.*"))
                .filter(target -> !Files.exists(folder.resolve(target).normalize()))
                .map(target -> page + " -> " + target);
    }
}
