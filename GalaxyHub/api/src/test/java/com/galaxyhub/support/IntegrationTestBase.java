package com.galaxyhub.support;

import java.util.Arrays;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Full-stack tests against the galaxyhub_test database. Every property is set here explicitly,
 * so tests never depend on galaxyhub\.env. Each test truncates the shop schema first.
 */
@SpringBootTest(properties = {
        "spring.datasource.url=jdbc:postgresql://localhost:5432/galaxyhub_test",
        "spring.datasource.username=gh_app",
        "spring.datasource.password=gh_app_dev",
        "galaxyhub.jwt.secret=test-jwt-secret-0123456789-abcdefghijklmnopqrstuvwxyz",
        "galaxyhub.public-url=http://localhost:3000",
        "galaxyhub.seed.enabled=false",
        "galaxyhub.jobs.enabled=false",
        "galaxyhub.payflow.secret-key=sk_test_galaxyhub_stub",
        "galaxyhub.payflow.webhook-secret=whsec_test_secret",
        "galaxyhub.payflow.connect-timeout=1s",
        "galaxyhub.payflow.read-timeout=3s",
})
@AutoConfigureMockMvc
public abstract class IntegrationTestBase {
    public static final StubPayFlowServer PAYFLOW = new StubPayFlowServer();
    public static final String CSRF = "X-Requested-With";
    public static final String CSRF_VALUE = "galaxyhub-web";

    @DynamicPropertySource
    static void payflow(DynamicPropertyRegistry r) {
        r.add("galaxyhub.payflow.base-url", PAYFLOW::baseUrl);
    }

    @Autowired protected MockMvc mvc;
    @Autowired protected JdbcClient jdbc;
    @Autowired protected JsonMapper json;

    @BeforeEach
    void cleanDatabase() {
        PAYFLOW.reset();
        jdbc.sql("truncate shop.processed_webhook_events, shop.stock_reservations, shop.order_items, shop.orders, "
                + "shop.cart_items, shop.carts, shop.customers, shop.product_variants, shop.products restart identity cascade").update();
        long s = jdbc.sql("insert into shop.products(slug,name,series,tagline,description,highlights,sort_order) values "
                + "('test-phone','Test Phone S','Galaxy S','A test phone','desc','[\"Fast\"]',1) returning id").query(Long.class).single();
        long z = jdbc.sql("insert into shop.products(slug,name,series,tagline,description,highlights,sort_order) values "
                + "('test-fold','Test Fold Z','Galaxy Z','A test foldable','desc','[]',2) returning id").query(Long.class).single();
        variant("TS-256-BLK", s, "Black", "#000000", "256GB", 7999900, 10);
        variant("TS-512-BLK", s, "Black", "#000000", "512GB", 8999900, 3);
        variant("TZ-512-SLV", z, "Silver", "#C0C0C0", "512GB", 18699900, 0);
        variant("TZ-256-BLU", z, "Blue", "#2233AA", "256GB", 17499900, 5);
    }

    private void variant(String sku, long pid, String colour, String hex, String storage, long price, int stock) {
        jdbc.sql("insert into shop.product_variants(sku,product_id,colour,colour_hex,storage,price,stock,image) "
                        + "values (:sku,:pid,:c,:h,:s,:p,:st,:img)")
                .param("sku", sku).param("pid", pid).param("c", colour).param("h", hex).param("s", storage)
                .param("p", price).param("st", stock).param("img", "/products/" + sku.toLowerCase() + ".svg").update();
    }

    protected int stock(String sku) {
        return jdbc.sql("select stock from shop.product_variants where sku = :s").param("s", sku).query(Integer.class).single();
    }

    protected JsonNode read(MvcResult r) throws Exception {
        return json.readTree(r.getResponse().getContentAsByteArray());
    }

    /** Registers a customer and returns the session cookie. */
    protected Cookie register(String email) throws Exception {
        MvcResult r = mvc.perform(post("/api/auth/register").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"name\":\"Asha Rao\",\"email\":\"" + email + "\",\"password\":\"Passw0rd!\",\"mobile\":\"9876543210\"}"))
                .andExpect(status().isCreated()).andReturn();
        return Arrays.stream(r.getResponse().getCookies()).filter(c -> c.getName().equals("gh_session")).findFirst().orElseThrow();
    }

    /** A state-changing JSON request from the web app (cookie + CSRF header). */
    protected MockHttpServletRequestBuilder web(MockHttpServletRequestBuilder b, Cookie session, String body) {
        b.cookie(session).header(CSRF, CSRF_VALUE).contentType(MediaType.APPLICATION_JSON);
        return body == null ? b : b.content(body);
    }

    protected static final String ADDRESS = "{\"shippingName\":\"Asha Rao\",\"mobile\":\"9876543210\",\"addressLine1\":\"12 MG Road\","
            + "\"addressLine2\":\"Flat 4B\",\"city\":\"Bengaluru\",\"state\":\"Karnataka\",\"pincode\":\"560001\"}";
}
