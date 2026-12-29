package dev.universaladmin.schedule;

import dev.universaladmin.action.ActionResult;
import dev.universaladmin.action.ValidationError;
import dev.universaladmin.core.id.Key;
import dev.universaladmin.gui.GuiForm;
import dev.universaladmin.localization.ComponentMessages;
import dev.universaladmin.localization.MessageKey;
import dev.universaladmin.localization.MessageService;
import dev.universaladmin.localization.Words;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.serializer.plain.PlainTextComponentSerializer;
import org.bukkit.Bukkit;
import org.bukkit.Material;
import org.bukkit.World;

/**
 * What UniversalAdmin's own {@link TaskKind}s share: texts in one section of
 * the language files, and the inputs that more than one of them has.
 */
public abstract class CoreTaskKind implements TaskKind {

    /** The choice "all of them" and the choice "leave as it is" - stored as nothing. */
    private static final String ALL = "*";
    private static final String KEEP = "keep";
    private static final int SHOWN_LINES = 6;
    private static final int SHOWN_LENGTH = 60;

    private final Key id;
    private final Material icon;
    private final String section;
    protected final MessageService messages;
    protected final Words words;

    /** @param section where its texts are, e.g. {@code server.task.restart} with {@code .name} and {@code .description} */
    protected CoreTaskKind(String id, Material icon, String section, MessageService messages) {
        this.id = Key.core(id);
        this.icon = icon;
        this.section = section;
        this.messages = messages;
        this.words = new Words(messages);
    }

    @Override
    public final Key id() {
        return id;
    }

    @Override
    public final Material icon() {
        return icon;
    }

    @Override
    public final MessageKey name() {
        return MessageKey.of(section + ".name");
    }

    @Override
    public final MessageKey description() {
        return MessageKey.of(section + ".description");
    }

    // --- Texts --------------------------------------------------------------------

    protected final Component text(String key, Object... args) {
        return ComponentMessages.render(plain(key, args));
    }

    /** The text itself, for use in another one. */
    protected final String plain(String key, Object... args) {
        return messages.get(MessageKey.of(key), args);
    }

    /** The first lines of something longer, each cut off where it gets too long - a tooltip is not a page. */
    protected static List<String> preview(List<String> all) {
        List<String> lines = new ArrayList<>();
        for (String line : all.subList(0, Math.min(SHOWN_LINES, all.size()))) {
            String single = line.replaceAll("(?i)<(newline|br)>", " / ");
            String plain = PlainTextComponentSerializer.plainText().serialize(ComponentMessages.render(single));
            lines.add(plain.length() <= SHOWN_LENGTH ? single : plain.substring(0, SHOWN_LENGTH) + "...");
        }
        if (all.size() > SHOWN_LINES) {
            lines.add("+ " + (all.size() - SHOWN_LINES));
        }
        return lines;
    }

    protected static Optional<ValidationError> invalid(String key, Object... args) {
        return Optional.of(ValidationError.of(ActionResult.FailureReason.VALIDATION, MessageKey.of(key), args));
    }

    // --- Inputs --------------------------------------------------------------------

    /** Options whose labels are the texts of {@code labels}, one per id. */
    protected final List<GuiForm.Option> choices(String labels, String... ids) {
        List<GuiForm.Option> options = new ArrayList<>();
        for (String choice : ids) {
            options.add(new GuiForm.Option(choice, text(labels + "." + choice)));
        }
        return options;
    }

    /** "Leave as it is" before the others. */
    protected static List<GuiForm.Option> orKeep(Component keep, List<GuiForm.Option> options) {
        List<GuiForm.Option> all = new ArrayList<>();
        all.add(new GuiForm.Option(KEEP, keep));
        all.addAll(options);
        return all;
    }

    /** All worlds, or one of this server - or {@code current}, which may be one of another server. */
    protected static List<GuiForm.Option> worlds(Component all, String current) {
        Set<String> names = new TreeSet<>(Bukkit.getWorlds().stream().map(World::getName).toList());
        if (!current.isEmpty()) {
            names.add(current);
        }
        List<GuiForm.Option> options = new ArrayList<>();
        options.add(new GuiForm.Option(ALL, all));
        names.forEach(name -> options.add(new GuiForm.Option(name, Component.text(name))));
        return options;
    }

    /** What was chosen - nothing for "all" and "leave as it is". */
    protected static String chosen(GuiForm.Response response, String key) {
        String choice = response.choice(key);
        return choice.equals(ALL) || choice.equals(KEEP) ? "" : choice;
    }
}
