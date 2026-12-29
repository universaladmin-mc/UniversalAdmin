package dev.universaladmin.modules.chat.protection.detect;

/** Efforts for tests that must not depend on how busy the machine is. */
public final class Efforts {

    private Efforts() {
    }

    /** Only counts; its clock stands still. */
    public static Effort withoutClock() {
        return new Effort(Effort.LIMIT, () -> 0);
    }
}
