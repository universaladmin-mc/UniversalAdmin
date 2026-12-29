package dev.universaladmin.doctor;

import dev.universaladmin.localization.MessageKey;
import java.util.List;

/** Arguments of a line of the core that are texts themselves, so that every reader gets them in their language. */
sealed interface Words {

    /** A text with arguments of its own. */
    record Text(MessageKey key, List<Object> arguments) implements Words {
    }

    /** What the menu calls something, and what the code calls it if the menu does not know it. */
    record Name(MessageKey key, String otherwise) implements Words {
    }

    /** One after the other, with commas between them. */
    record Many(List<?> parts) implements Words {
    }
}
