package dev.universaladmin.doctor;

/** Bytes for people. */
final class Sizes {

    static final long MEGABYTE = 1024L * 1024;
    static final long GIGABYTE = 1024 * MEGABYTE;

    private Sizes() {
    }

    /** {@code 312 MB}, from ten gigabytes on {@code 48 GB} - whole numbers, they read the same in every language. */
    static String text(long bytes) {
        return bytes >= 10 * GIGABYTE ? bytes / GIGABYTE + " GB" : (bytes + MEGABYTE - 1) / MEGABYTE + " MB";
    }
}
