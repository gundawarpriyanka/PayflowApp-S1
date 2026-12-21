package com.galaxyhub.order;

import java.time.Duration;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

import tools.jackson.databind.JsonNode;

import com.galaxyhub.support.IntegrationTestBase;
import com.galaxyhub.support.StubPayFlowServer;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CheckoutAndSyncApiTest extends IntegrationTestBase {
    @Autowired OrderService orderService;

    private String checkout(Cookie s, String body) throws Exception {
        JsonNode r = read(mvc.perform(web(post("/api/checkout"), s, body)).andExpect(status().isOk()).andReturn());
        assertThat(r.path("checkoutUrl").asString()).startsWith("http://localhost:3100/checkout/cs_test_");
        return r.path("orderId").asString();
    }

    private Cookie customerWithCart() throws Exception {
        Cookie s = register("buyer@example.com");
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-256-BLK\",\"quantity\":2}")).andExpect(status().isOk());
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TZ-256-BLU\",\"quantity\":1}")).andExpect(status().isOk());
        return s;
    }

    @Test
    void checkoutCreatesOrderReservesStockAndCallsPayFlowWithServerSidePrices() throws Exception {
        Cookie s = customerWithCart();
        // Tampered client data (amount/total/prices) must be ignored.
        String tampered = ADDRESS.replace("}", ",\"amount\":100,\"total\":100,\"items\":[{\"sku\":\"TS-256-BLK\",\"unitPrice\":1,\"quantity\":2}]}");
        String orderId = checkout(s, tampered);
        long expected = 2 * 7999900L + 17499900L;

        assertThat(orderId).matches("GH-ORD-\\d{5,}");
        assertThat(stock("TS-256-BLK")).isEqualTo(8);
        assertThat(stock("TZ-256-BLU")).isEqualTo(4);

        var calls = PAYFLOW.requests("POST", "/api/v1/payments");
        assertThat(calls).hasSize(1);
        var call = calls.get(0);
        assertThat(call.header("Authorization")).isEqualTo("Bearer sk_test_galaxyhub_stub");
        assertThat(call.header("Idempotency-Key")).isEqualTo(orderId + "-1");
        assertThat(call.header("Content-Type")).startsWith("application/json");
        JsonNode body = json.readTree(call.body());
        assertThat(body.path("order_id").asString()).isEqualTo(orderId);
        assertThat(body.path("amount").asLong()).isEqualTo(expected);
        assertThat(body.path("currency").asString()).isEqualTo("INR");
        assertThat(body.path("customer_id").asString()).matches("GH-CUST-\\d{6}");
        assertThat(body.path("description").asString()).isEqualTo("GalaxyHub order " + orderId + " \u2013 3 item(s)");
        assertThat(body.path("return_url").asString()).isEqualTo("http://localhost:3000/orders/" + orderId + "/result");
        assertThat(body.path("cancel_url").asString()).isEqualTo("http://localhost:3000/orders/" + orderId + "/result?cancelled=1");
        assertThat(body.path("metadata").path("source").asString()).isEqualTo("galaxyhub");

        mvc.perform(get("/api/cart").cookie(s)).andExpect(jsonPath("$.items", hasSize(0)));
        mvc.perform(get("/api/orders/" + orderId).cookie(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.paymentStatus").value("REQUIRES_PAYMENT_METHOD"))
                .andExpect(jsonPath("$.total").value(expected))
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].unitPrice").value(7999900))
                .andExpect(jsonPath("$.shipping.city").value("Bengaluru"))
                .andExpect(jsonPath("$.checkoutUrl").exists());
        mvc.perform(get("/api/orders").cookie(s)).andExpect(jsonPath("$", hasSize(1)));
        // Another customer cannot see it
        Cookie other = register("other@example.com");
        mvc.perform(get("/api/orders/" + orderId).cookie(other)).andExpect(status().isNotFound());
    }

    @Test
    void syncSucceededMarksPaidAndKeepsStockTaken() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        String paymentId = PAYFLOW.payments.keySet().iterator().next();
        PAYFLOW.setStatus(paymentId, "SUCCEEDED");
        mvc.perform(get("/api/orders/" + orderId).cookie(s)).andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PAID"))
                .andExpect(jsonPath("$.paymentStatus").value("SUCCEEDED"))
                .andExpect(jsonPath("$.paidAt").exists())
                .andExpect(jsonPath("$.checkoutUrl").doesNotExist());
        assertThat(stock("TS-256-BLK")).isEqualTo(8);
        assertThat(reservationStatuses(orderId)).containsOnly("CONSUMED");
    }

    @Test
    void syncFailedReleasesStockAndRetryCreatesNewAttempt() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        String paymentId = PAYFLOW.payments.keySet().iterator().next();
        PAYFLOW.setStatus(paymentId, "FAILED");
        mvc.perform(get("/api/orders/" + orderId).cookie(s))
                .andExpect(jsonPath("$.status").value("PAYMENT_FAILED"))
                .andExpect(jsonPath("$.paymentFailureMessage").value("Your card was declined"))
                .andExpect(jsonPath("$.canRetry").value(true));
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
        assertThat(stock("TZ-256-BLU")).isEqualTo(5);

        JsonNode retry = read(mvc.perform(web(post("/api/orders/" + orderId + "/retry-payment"), s, null))
                .andExpect(status().isOk()).andReturn());
        assertThat(retry.path("orderId").asString()).isEqualTo(orderId);
        assertThat(stock("TS-256-BLK")).isEqualTo(8);
        var calls = PAYFLOW.requests("POST", "/api/v1/payments");
        assertThat(calls).hasSize(2);
        assertThat(calls.get(1).header("Idempotency-Key")).isEqualTo(orderId + "-2");
        mvc.perform(get("/api/orders/" + orderId).cookie(s))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT"))
                .andExpect(jsonPath("$.paymentAttempts").value(2));
        // Pending order cannot be retried
        mvc.perform(web(post("/api/orders/" + orderId + "/retry-payment"), s, null))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("invalid_order_state"));
    }

    @Test
    void syncCancelledReleasesStock() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        PAYFLOW.setStatus(PAYFLOW.payments.keySet().iterator().next(), "CANCELLED");
        mvc.perform(get("/api/orders/" + orderId).cookie(s)).andExpect(jsonPath("$.status").value("CANCELLED"));
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
        assertThat(reservationStatuses(orderId)).containsOnly("RELEASED");
    }

    @Test
    void pendingStaysPendingAndAmountMismatchIsNeverPaid() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        StubPayFlowServer.Payment p = PAYFLOW.payments.values().iterator().next();
        p.status = "PENDING";
        mvc.perform(get("/api/orders/" + orderId).cookie(s))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT")).andExpect(jsonPath("$.paymentStatus").value("PENDING"));
        p.status = "SUCCEEDED";
        p.amount = 100;
        mvc.perform(get("/api/orders/" + orderId).cookie(s))
                .andExpect(jsonPath("$.status").value("PENDING_PAYMENT")).andExpect(jsonPath("$.paymentStatus").value("AMOUNT_MISMATCH"));
    }

    @Test
    void outOfStockAtCheckoutRollsBackEverything() throws Exception {
        Cookie s = customerWithCart();
        jdbc.sql("update shop.product_variants set stock = 0 where sku = 'TZ-256-BLU'").update();
        mvc.perform(web(post("/api/checkout"), s, ADDRESS))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("out_of_stock"));
        assertThat(stock("TS-256-BLK")).isEqualTo(10); // the first line's decrement was rolled back
        assertThat(jdbc.sql("select count(*) from shop.orders").query(Long.class).single()).isZero();
        assertThat(PAYFLOW.requests).isEmpty();
        mvc.perform(get("/api/cart").cookie(s)).andExpect(jsonPath("$.items", hasSize(2)));
    }

    @Test
    void payflowErrorReleasesStockAndKeepsCart() throws Exception {
        Cookie s = customerWithCart();
        PAYFLOW.failCreateWith = 500;
        mvc.perform(web(post("/api/checkout"), s, ADDRESS))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("payment_provider_unavailable"));
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
        assertThat(stock("TZ-256-BLU")).isEqualTo(5);
        mvc.perform(get("/api/cart").cookie(s)).andExpect(jsonPath("$.items", hasSize(2)));
        mvc.perform(get("/api/orders").cookie(s)).andExpect(jsonPath("$[0].status").value("PAYMENT_FAILED"));

        PAYFLOW.failCreateWith = 400;
        mvc.perform(web(post("/api/checkout"), s, ADDRESS))
                .andExpect(status().isBadGateway())
                .andExpect(jsonPath("$.error.message").value("PayFlow could not start the payment: stub failure"));
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
    }

    @Test
    void emptyCartAndValidation() throws Exception {
        Cookie s = register("empty@example.com");
        mvc.perform(web(post("/api/checkout"), s, ADDRESS))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("cart_empty"));
        mvc.perform(web(post("/api/checkout"), s, "{\"shippingName\":\"A\"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("validation_error"));
    }

    @Test
    void reservationExpiryExpiresOrderAndReleasesStock() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        jdbc.sql("update shop.stock_reservations set expires_at = now() - interval '1 minute'").update();
        assertThat(orderService.expireReservations()).isEqualTo(1);
        assertThat(stock("TS-256-BLK")).isEqualTo(10);
        assertThat(PAYFLOW.requests("POST", "/api/v1/payments/")).hasSize(1); // best-effort cancel at PayFlow
        mvc.perform(get("/api/orders/" + orderId).cookie(s)).andExpect(jsonPath("$.status").value("EXPIRED"));
    }

    @Test
    void reconcilerSyncsOldPendingOrders() throws Exception {
        Cookie s = customerWithCart();
        String orderId = checkout(s, ADDRESS);
        PAYFLOW.setStatus(PAYFLOW.payments.keySet().iterator().next(), "SUCCEEDED");
        assertThat(orderService.reconcilePending(Duration.ofSeconds(-5))).isEqualTo(1);
        assertThat(jdbc.sql("select status from shop.orders where order_id = :id").param("id", orderId)
                .query(String.class).single()).isEqualTo("PAID");
    }

    private java.util.List<String> reservationStatuses(String orderId) {
        return jdbc.sql("select status from shop.stock_reservations where order_id = :id").param("id", orderId).query(String.class).list();
    }
}
