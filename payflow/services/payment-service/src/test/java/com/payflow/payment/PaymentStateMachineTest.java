package com.payflow.payment;

import com.payflow.common.web.ApiException;
import com.payflow.payment.domain.PaymentStateMachine;
import com.payflow.payment.domain.PaymentStatus;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

import static com.payflow.payment.domain.PaymentStatus.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.assertThatCode;

/** Exhaustive check of all 7 x 7 status pairs against the contract's transition table. */
class PaymentStateMachineTest {

    private static final Map<PaymentStatus, Set<PaymentStatus>> EXPECTED = Map.of(
            CREATED, EnumSet.of(REQUIRES_PAYMENT_METHOD),
            REQUIRES_PAYMENT_METHOD, EnumSet.of(PROCESSING, CANCELLED),
            PROCESSING, EnumSet.of(SUCCEEDED, FAILED, PENDING, CANCELLED),
            PENDING, EnumSet.of(SUCCEEDED, FAILED),
            SUCCEEDED, EnumSet.noneOf(PaymentStatus.class),
            FAILED, EnumSet.noneOf(PaymentStatus.class),
            CANCELLED, EnumSet.noneOf(PaymentStatus.class));

    @Test
    void everyPairMatchesTheContract() {
        int allowed = 0, rejected = 0;
        for (PaymentStatus from : PaymentStatus.values()) {
            for (PaymentStatus to : PaymentStatus.values()) {
                boolean expected = EXPECTED.get(from).contains(to);
                assertThat(PaymentStateMachine.canTransition(from, to)).as(from + " -> " + to).isEqualTo(expected);
                if (expected) {
                    allowed++;
                    assertThatCode(() -> PaymentStateMachine.assertTransition(from, to)).doesNotThrowAnyException();
                } else {
                    rejected++;
                    assertThatThrownBy(() -> PaymentStateMachine.assertTransition(from, to))
                            .isInstanceOfSatisfying(ApiException.class, e -> {
                                assertThat(e.getStatus().value()).isEqualTo(409);
                                assertThat(e.getCode()).isEqualTo("invalid_state_transition");
                            });
                }
            }
        }
        assertThat(allowed).isEqualTo(9);
        assertThat(rejected).isEqualTo(40);
    }

    @Test
    void terminalStatesHaveNoExits() {
        for (PaymentStatus s : PaymentStatus.values()) {
            assertThat(PaymentStateMachine.allowedFrom(s).isEmpty()).as(s.name()).isEqualTo(s.isTerminal());
        }
    }

    @Test
    void nullsAreRejected() {
        assertThat(PaymentStateMachine.canTransition(null, CREATED)).isFalse();
        assertThat(PaymentStateMachine.canTransition(CREATED, null)).isFalse();
    }
}
