package com.galaxyhub.payflow;

/** The subset of PayFlow's payment object GalaxyHub uses (PayFlow JSON is snake_case). */
public record PayFlowPayment(String paymentId, String orderId, long amount, String currency, String status,
                             String checkoutUrl, String failureCode, String failureMessage, String cancellationReason) {}
