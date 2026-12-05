package com.autoapplicant.domain.document.design;

/**
 * A layout request did not come back as a layout the renderer can draw. The {@link Reason} name
 * is sent to clients as a stable code; the message is an English fallback.
 */
public class CvLayoutRejectedException extends RuntimeException {

    public enum Reason {
        /** The request asked for nothing a layout spec can express, or for no change. */
        EMPTY,
        /** The model's reply stayed outside the vocabulary after one retry. */
        INVALID
    }

    private final Reason reason;

    public CvLayoutRejectedException(Reason reason, String message) {
        super(message);
        this.reason = reason;
    }

    public CvLayoutRejectedException(Reason reason, String message, Throwable cause) {
        super(message, cause);
        this.reason = reason;
    }

    public Reason reason() {
        return reason;
    }
}
