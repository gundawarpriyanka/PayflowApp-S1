package com.galaxyhub.payflow;

/** A PayFlow call failed. {@code unreachable} = network/timeout/5xx (safe to retry later). */
public class PayFlowException extends RuntimeException {
    private final int httpStatus;
    private final String code;
    private final boolean unreachable;

    public PayFlowException(int httpStatus, String code, String message, boolean unreachable, Throwable cause) {
        super(message, cause);
        this.httpStatus = httpStatus;
        this.code = code;
        this.unreachable = unreachable;
    }

    public int httpStatus() { return httpStatus; }
    public String code() { return code; }
    public boolean unreachable() { return unreachable; }
}
