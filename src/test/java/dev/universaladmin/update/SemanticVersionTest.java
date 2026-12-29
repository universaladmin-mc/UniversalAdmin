package dev.universaladmin.update;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class SemanticVersionTest {

    @Test
    void aReleaseIsNewerThanItsPreReleases() {
        assertTrue(SemanticVersion.isNewer("1.0.0", "1.0.0-rc.1"));
        assertTrue(SemanticVersion.isNewer("1.0.0", "0.1.0-alpha.5"));
        assertFalse(SemanticVersion.isNewer("1.0.0-rc.1", "1.0.0"));
    }

    @Test
    void numericPreReleaseIdentifiersCompareNumerically() {
        assertTrue(SemanticVersion.isNewer("0.1.0-alpha.10", "0.1.0-alpha.9"));
        assertTrue(SemanticVersion.isNewer("1.0.0-beta", "1.0.0-alpha.9"));
        assertTrue(SemanticVersion.isNewer("1.0.0-alpha.1", "1.0.0-alpha"));
    }

    @Test
    void neverOffersADowngradeOrTheSameVersion() {
        assertFalse(SemanticVersion.isNewer("1.0.0", "1.0.1"));
        assertFalse(SemanticVersion.isNewer("1.2.0", "1.10.0"));
        assertFalse(SemanticVersion.isNewer("1.0.0", "1.0.0"));
        assertFalse(SemanticVersion.isNewer("v1.0.0", "1.0.0"));
    }

    /** An extension with "1.2" as its version was never downloaded on its own, and offered an older release. */
    @Test
    void thePatchMayBeLeftOut() {
        assertTrue(SemanticVersion.isNewer("1.3", "1.2"));
        assertFalse(SemanticVersion.isNewer("1.2", "1.3"));
        assertFalse(SemanticVersion.isNewer("1.2", "1.2.0"));
        assertTrue(SemanticVersion.sameMajor("1.3", "1.2"));
    }

    @Test
    void dateVersionsAreTooLongForAnIntAndStillCompare() {
        assertTrue(SemanticVersion.isNewer("1.0.20261206120000", "1.0.20261205120000"));
        assertTrue(SemanticVersion.isNewer("1.0.0-alpha.99999999999999999999", "1.0.0-alpha.9"));
        assertTrue(SemanticVersion.isNewer("1.0.0-alpha..1", "1.0.0-alpha"));
        // Longer than that is not a number we compare - it must not throw either.
        assertTrue(SemanticVersion.isNewer("1.0.99999999999999999999", "1.0.0"));
    }

    @Test
    void unparsableVersionsFallBackToInequality() {
        assertTrue(SemanticVersion.isNewer("nightly", "1.0.0"));
        assertFalse(SemanticVersion.isNewer("nightly", "nightly"));
    }
}
