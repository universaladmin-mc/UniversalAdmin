package dev.universaladmin.doctor;

/**
 * An argument the page shows and the report file does not - the name of a
 * server, the message of an exception.
 *
 * @param shown    for the page and the console
 * @param inReport what the report file says instead, {@code null} for "not shown"
 */
record PrivateText(String shown, String inReport) {

    static PrivateText of(String shown) {
        return new PrivateText(shown, null);
    }
}
