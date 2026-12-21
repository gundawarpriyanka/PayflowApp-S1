package com.payflow.payment;

import com.payflow.common.web.ApiException;
import com.payflow.payment.service.TestPaymentMethods;
import com.payflow.payment.service.TestPaymentMethods.ConfirmRequest;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class TestPaymentMethodsTest {

    private static ConfirmRequest card(String number) { return new ConfirmRequest("CARD", null, number, "12/30", "123", null, null); }
    private static ConfirmRequest upi(String vpa) { return new ConfirmRequest("UPI", vpa, null, null, null, null, null); }

    @Test
    void testCardsMapToOutcomesAndKeepOnlyLast4() {
        assertThat(TestPaymentMethods.resolve(card("4242 4242 4242 4242"))).isEqualTo(new TestPaymentMethods.Resolved("CARD", "•••• 4242", "SUCCESS"));
        assertThat(TestPaymentMethods.resolve(card("4000000000000002")).outcome()).isEqualTo("FAILURE");
        assertThat(TestPaymentMethods.resolve(card("4000000000000259")).outcome()).isEqualTo("PENDING");
        assertThat(TestPaymentMethods.resolve(card("4000-0000-0000-0119")).outcome()).isEqualTo("TIMEOUT");
        assertThat(TestPaymentMethods.resolve(card("4000000000000002")).detail()).isEqualTo("•••• 0002");
    }

    @Test
    void nonTestCardsAreRejected() {
        assertThatThrownBy(() -> TestPaymentMethods.resolve(card("5555555555554444")))
                .isInstanceOfSatisfying(ApiException.class, e -> {
                    assertThat(e.getStatus().value()).isEqualTo(400);
                    assertThat(e.getCode()).isEqualTo("validation_error");
                    assertThat(e.getMessage()).isEqualTo("Use a PayFlow test card");
                });
        assertThatThrownBy(() -> TestPaymentMethods.resolve(new ConfirmRequest("CARD", null, "4242424242424242", "01/20", "123", null, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("past");
        assertThatThrownBy(() -> TestPaymentMethods.resolve(new ConfirmRequest("CARD", null, "4242424242424242", "12/30", "12", null, null)))
                .isInstanceOf(ApiException.class).hasMessageContaining("card_cvc");
    }

    @Test
    void upiRules() {
        assertThat(TestPaymentMethods.resolve(upi("success@payflow")).outcome()).isEqualTo("SUCCESS");
        assertThat(TestPaymentMethods.resolve(upi("failure@payflow")).outcome()).isEqualTo("FAILURE");
        assertThat(TestPaymentMethods.resolve(upi("pending@payflow")).outcome()).isEqualTo("PENDING");
        assertThat(TestPaymentMethods.resolve(upi("timeout@payflow")).outcome()).isEqualTo("TIMEOUT");
        var other = TestPaymentMethods.resolve(upi("ravi.kumar@okhdfc"));
        assertThat(other.outcome()).isEqualTo("SUCCESS");
        assertThat(other.detail()).isEqualTo("ra•••@okhdfc");
        assertThatThrownBy(() -> TestPaymentMethods.resolve(upi("not-a-vpa"))).isInstanceOf(ApiException.class);
    }

    @Test
    void netbankingAndOverrides() {
        assertThat(TestPaymentMethods.resolve(new ConfirmRequest("NETBANKING", null, null, null, null, "hdfc", null)))
                .isEqualTo(new TestPaymentMethods.Resolved("NETBANKING", "HDFC", "SUCCESS"));
        assertThat(TestPaymentMethods.resolve(new ConfirmRequest("NETBANKING", null, null, null, null, "SBIN", "FAILURE")).outcome()).isEqualTo("FAILURE");
        assertThat(TestPaymentMethods.resolve(new ConfirmRequest("UPI", "success@payflow", null, null, null, null, "CANCELLED")).outcome()).isEqualTo("CANCELLED");
        assertThatThrownBy(() -> TestPaymentMethods.resolve(new ConfirmRequest("NETBANKING", null, null, null, null, "XXXX", null))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> TestPaymentMethods.resolve(new ConfirmRequest("UPI", "success@payflow", null, null, null, null, "MAYBE"))).isInstanceOf(ApiException.class);
        assertThatThrownBy(() -> TestPaymentMethods.resolve(new ConfirmRequest("CASH", null, null, null, null, null, null))).isInstanceOf(ApiException.class);
    }

    @Test
    void confirmRequestNeverPrintsCardData() {
        assertThat(card("4242424242424242").toString()).doesNotContain("4242").doesNotContain("123");
    }
}
