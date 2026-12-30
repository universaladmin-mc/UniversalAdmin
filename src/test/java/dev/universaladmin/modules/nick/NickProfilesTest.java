package dev.universaladmin.modules.nick;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.when;

import com.destroystokyo.paper.profile.PlayerProfile;
import com.destroystokyo.paper.profile.ProfileProperty;
import java.time.Instant;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import org.bukkit.Bukkit;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

class NickProfilesTest {

    private final UUID id = UUID.randomUUID();
    /** Says whose skin it is, in the part that Mojang signs. */
    private final ProfileProperty own = new ProfileProperty("textures", "of Juniper_V", "signed");
    private final ProfileProperty other = new ProfileProperty("something", "else");

    private Set<ProfileProperty> worn(NickRecord.Skin skin) {
        PlayerProfile real = mock(PlayerProfile.class);
        when(real.getId()).thenReturn(id);
        when(real.getProperties()).thenReturn(Set.of(own, other));
        Set<ProfileProperty> set = new HashSet<>();
        PlayerProfile disguised = mock(PlayerProfile.class);
        doAnswer(call -> set.add(call.getArgument(0))).when(disguised).setProperty(any());
        try (MockedStatic<Bukkit> bukkit = mockStatic(Bukkit.class)) {
            bukkit.when(() -> Bukkit.createProfileExact(any(), anyString())).thenReturn(disguised);
            NickProfiles.disguise(real, new NickRecord(id, "Juniper_V", "Thistle", skin, Instant.now()));
            bukkit.verify(() -> Bukkit.createProfileExact(id, "Thistle"));
        }
        return set;
    }

    @Test
    void anotherSkinTakesThePlaceOfTheOneThatNamesThePlayer() {
        assertEquals(Set.of(other, new ProfileProperty("textures", "of MHF_Steve", "signed, too")),
                worn(new NickRecord.Skin("MHF_Steve", "of MHF_Steve", "signed, too")));
    }

    /** Changed in any way, no client would show it: what it says about the player stays. */
    @Test
    void theOwnSkinIsPassedOnAsMojangSignedIt() {
        assertEquals(Set.of(own, other), worn(null));
    }
}
