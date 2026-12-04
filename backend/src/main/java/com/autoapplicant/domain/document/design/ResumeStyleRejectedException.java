package com.autoapplicant.domain.document.design;

/**
 * A style request did not come back as a change the builder can make. The {@link Reason} name is
 * sent to clients as a stable code; the message is an English fallback.
 */
public class ResumeStyleRejectedException extends RuntimeException {

    public enum Reason {
        /** The request asked for something the design settings cannot express. */
        EMPTY,
        /** The reply named a setting that does not exist or a value outside its control. */
        INVALID
    }

    private final Reason reason;

    public ResumeStyleRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public ResumeStyleRejectedException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
