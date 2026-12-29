package dev.universaladmin.login;

/** The database failed or took too long. The message is the reason in words, for one line in the server log. */
public final class NoAnswerException extends Exception {

    public NoAnswerException(String reason) {
        this(reason, null);
    }

    NoAnswerException(String reason, Throwable cause) {
        super(reason, cause);
    }
}
