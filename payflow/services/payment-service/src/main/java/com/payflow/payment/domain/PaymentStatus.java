package com.payflow.payment.domain;

public enum PaymentStatus {
    CREATED, REQUIRES_PAYMENT_METHOD, PROCESSING, PENDING, SUCCEEDED, FAILED, CANCELLED;

    public boolean isTerminal() {
        return this == SUCCEEDED || this == FAILED || this == CANCELLED;
    }
}
