package dev.universaladmin.modules.ranks;

import dev.universaladmin.settings.SettingDefinition;
import dev.universaladmin.settings.SettingKey;
import dev.universaladmin.settings.SettingTypes;
import dev.universaladmin.settings.SettingsService;
import java.util.List;
import java.util.Optional;

public final class RanksSettings {

    public static final SettingKey<Boolean> PROTECT_OPERATORS = SettingKey.of("ranks", "ranks.protect-operators");

    /** The ranks have the permissions of this version - an update alone adds none, see {@link RankRights}. */
    public static final SettingKey<String> RIGHTS_VERSION = SettingKey.of("ranks", "ranks.rights-version");

    private RanksSettings() {
    }

    static List<SettingDefinition<?>> all() {
        return List.of(SettingDefinition.builder(PROTECT_OPERATORS, SettingTypes.BOOLEAN, true)
                .description("Staff who are not operators cannot act against operators.")
                // Whoever may change settings in the game could otherwise lift the protection first.
                .sensitive(true)
                .build(),
                SettingDefinition.builder(RIGHTS_VERSION, SettingTypes.STRING, RankRights.NEWEST.toString())
                        .description("The staff ranks have the permissions they had in this version of UniversalAdmin.")
                        .validator(value -> RightsVersion.parse(value).isPresent() ? Optional.empty()
                                : Optional.of("expected a version like " + RankRights.NEWEST))
                        // The same: nobody gives their own rank more in the game.
                        .sensitive(true)
                        .requiresRestart(true)
                        .build());
    }

    public static RightsVersion rightsVersion(SettingsService settings) {
        return RightsVersion.parse(settings.get(RIGHTS_VERSION)).orElse(RankRights.FIRST);
    }
}
