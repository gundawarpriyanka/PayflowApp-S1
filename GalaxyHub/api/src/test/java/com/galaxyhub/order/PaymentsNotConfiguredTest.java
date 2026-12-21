package com.galaxyhub.order;

import java.util.Arrays;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Empty PAYFLOW_SECRET_KEY: checkout answers 503 with setup guidance and touches nothing. */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/galaxyhub_test",
        "spring.datasource.username=gh_app",
        "spring.datasource.password=gh_app_dev",
        "galaxyhub.jwt.secret=test-jwt-secret-0123456789-abcdefghijklmnopqrstuvwxyz",
        "galaxyhub.seed.enabled=false",
        "galaxyhub.jobs.enabled=false",
        "galaxyhub.payflow.base-url=http://127.0.0.1:9",
        "galaxyhub.payflow.secret-key=",
        "galaxyhub.payflow.webhook-secret=",
})
@AutoConfigureMockMvc
class PaymentsNotConfiguredTest {
    @Autowired MockMvc mvc;
    @Autowired JdbcClient jdbc;

    @Test
    void checkoutReturns503WithGuidance() throws Exception {
        jdbc.sql("truncate shop.processed_webhook_events, shop.stock_reservations, shop.order_items, shop.orders, "
                + "shop.cart_items, shop.carts, shop.customers restart identity cascade").update();
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"N C\",\"email\":\"nc@example.com\",\"password\":\"Passw0rd!\",\"mobile\":\"9876543210\"}"))
                .andExpect(status().isCreated()).andReturn();
        Cookie s = Arrays.stream(r.getResponse().getCookies()).filter(c -> c.getName().equals("gh_session")).findFirst().orElseThrow();
        mvc.perform(post("/api/checkout").cookie(s).header("X-Requested-With", "galaxyhub-web").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"shippingName\":\"N C\",\"mobile\":\"9876543210\",\"addressLine1\":\"1 Road\",\"city\":\"Pune\",\"state\":\"MH\",\"pincode\":\"411001\"}"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.error.code").value("payments_not_configured"))
                .andExpect(jsonPath("$.error.message").value(OrderService.NOT_CONFIGURED_MESSAGE));
        mvc.perform(post("/api/webhooks/payflow").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isServiceUnavailable());
    }
}
