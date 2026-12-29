package dev.universaladmin.modules.ranks;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import java.util.List;

public final class RanksSettings {

    public static final SettingKey<Boolean> PROTECT_OPERATORS = SettingKey.of("ranks", "ranks.protect-operators");

    private RanksSettings() {
    }

    static List<SettingDefinition<?>> all() {
        return List.of(SettingDefinition.builder(PROTECT_OPERATORS, SettingTypes.BOOLEAN, true)
                .description("Staff who are not operators cannot act against operators.")
                // Whoever may change settings in the game could otherwise lift the protection first.
                .sensitive(true)
                .build());
    }
}
