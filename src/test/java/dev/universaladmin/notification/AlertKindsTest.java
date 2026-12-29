package dev.universaladmin.notification;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.RETURNS_DEEP_STUBS;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import dev.universaladmin.localization.RealMessages;
import dev.universaladmin.module.BuiltInModules;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.mockito.MockedStatic;

/** Everything staff are told without having asked has a switch, or a reason not to have one. */
class AlertKindsTest {

    @TempDir
    private Path dataFolder;

    private List<AlertKind> kinds() throws ReflectiveOperationException, IOException {
        BuiltInModules modules = new BuiltInModules(dataFolder);
        List<AlertKind> kinds = new ArrayList<>();
        StaffAlerts alerts = mock(StaffAlerts.class);
        when(modules.platform().alerts()).thenReturn(alerts);
        doAnswer(call -> kinds.add(call.getArgument(0))).when(alerts).register(any());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class, RETURNS_DEEP_STUBS)) {
            modules.enable(bukkit);
        }
        return kinds;
    }

    @Test
    void everyModuleHasItsSwitches() throws ReflectiveOperationException, IOException {
        assertEquals(Set.of("punishments", "freeze-quits", "notes", "alts", "reports", "open-reports", "chat-protection", "performance",
                "scheduled-tasks", "failed-restores"), kinds().stream().map(kind -> kind.id().name()).collect(Collectors.toSet()));
    }

    @Test
    void everyKindHasItsTexts() throws ReflectiveOperationException, IOException {
        for (String language : List.of("en_US", "de_DE")) {
            for (AlertKind kind : kinds()) {
                assertTrue(RealMessages.load(language).has(kind.name()), language + ": " + kind.name());
                assertTrue(RealMessages.load(language).has(kind.description()), language + ": " + kind.description());
            }
        }
    }

    /** A module that sends to a permission sends to people who switched it off. See ADR 0041 for what may do so. */
    @Test
    void noModuleDecidesForItself() throws IOException {
        Pattern toAPermission = Pattern.compile("notifyStaff\\(\\s*\\w*Permissions?\\b");
        Set<String> found = new TreeSet<>();
        try (Stream<Path> tree = Files.walk(Path.of("src/main/java"))) {
            for (Path file : tree.filter(path -> path.toString().endsWith(".java")).toList()) {
                Matcher matcher = toAPermission.matcher(Files.readString(file));
                if (matcher.find() && !file.getFileName().toString().equals("InGameNotificationService.java")) {
                    found.add(file.getFileName().toString());
                }
            }
        }
        assertEquals(Set.of(), found);
    }
}
