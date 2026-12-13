package com.incubyte.ticketing.shared.errors;

public class RuleViolation extends RuntimeException {
    public final int status;
    public final String code;

    public RuleViolation(int status, String code, String detail) {
        super(detail);
        this.status = status;
        this.code = code;
    }
}
