package dev.universaladmin.update;

import java.io.IOException;

/** A failed check or download whose {@link UpdateProblem reason} staff can be told; the message is for the console. */
public final class UpdateException extends IOException {

    private static final long serialVersionUID = 1L;

    private final transient UpdateProblem problem;

    public UpdateException(String message, UpdateProblem.Reason reason, String... details) {
        super(message);
        this.problem = UpdateProblem.of(reason, details);
    }

    public UpdateProblem problem() {
        return problem;
    }
}
