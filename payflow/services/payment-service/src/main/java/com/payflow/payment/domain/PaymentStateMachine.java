package com.payflow.payment.domain;

import com.payflow.common.web.ApiException;
import org.springframework.http.HttpStatus;

import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.payflow.payment.domain.PaymentStatus.*;

/**
 * The ONLY place that decides which payment status changes are legal.
 * <pre>
 * CREATED                 -> REQUIRES_PAYMENT_METHOD
 * REQUIRES_PAYMENT_METHOD -> PROCESSING | CANCELLED
 * PROCESSING              -> SUCCEEDED | FAILED | PENDING | CANCELLED
 * PENDING                 -> SUCCEEDED | FAILED
 * SUCCEEDED, FAILED, CANCELLED are terminal.
 * </pre>
 */
public final class PaymentStateMachine {

    private static final Map<PaymentStatus, Set<PaymentStatus>> ALLOWED;

    static {
        Map<PaymentStatus, Set<PaymentStatus>> m = new EnumMap<>(PaymentStatus.class);
        m.put(CREATED, EnumSet.of(REQUIRES_PAYMENT_METHOD));
        m.put(REQUIRES_PAYMENT_METHOD, EnumSet.of(PROCESSING, CANCELLED));
        m.put(PROCESSING, EnumSet.of(SUCCEEDED, FAILED, PENDING, CANCELLED));
        m.put(PENDING, EnumSet.of(SUCCEEDED, FAILED));
        m.put(SUCCEEDED, EnumSet.noneOf(PaymentStatus.class));
        m.put(FAILED, EnumSet.noneOf(PaymentStatus.class));
        m.put(CANCELLED, EnumSet.noneOf(PaymentStatus.class));
        m.replaceAll((k, v) -> Collections.unmodifiableSet(v));
        ALLOWED = Collections.unmodifiableMap(m);
    }

    private PaymentStateMachine() {}

    public static boolean canTransition(PaymentStatus from, PaymentStatus to) {
        if (from == null || to == null) return false;
        return ALLOWED.get(from).contains(to);
    }

    public static Set<PaymentStatus> allowedFrom(PaymentStatus from) {
        return ALLOWED.get(from);
    }

    /** @throws ApiException 409 {@code invalid_state_transition} when the change is not allowed */
    public static void assertTransition(PaymentStatus from, PaymentStatus to) {
        if (!canTransition(from, to)) {
            throw new ApiException(HttpStatus.CONFLICT, "invalid_state_transition",
                    "Payment cannot move from " + from + " to " + to);
        }
    }
}
