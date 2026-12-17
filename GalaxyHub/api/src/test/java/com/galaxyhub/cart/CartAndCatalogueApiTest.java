package com.galaxyhub.cart;

import jakarta.servlet.http.Cookie;

import org.junit.jupiter.api.Test;

import com.galaxyhub.support.IntegrationTestBase;

import static org.hamcrest.Matchers.hasSize;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class CartAndCatalogueApiTest extends IntegrationTestBase {

    @Test
    void catalogueListSearchFilterAndDetail() throws Exception {
        mvc.perform(get("/api/products")).andExpect(status().isOk()).andExpect(jsonPath("$", hasSize(2)))
                .andExpect(jsonPath("$[0].slug").value("test-phone"))
                .andExpect(jsonPath("$[0].fromPrice").value(7999900))
                .andExpect(jsonPath("$[0].inStock").value(true))
                .andExpect(jsonPath("$[0].colours[0].hex").value("#000000"));
        mvc.perform(get("/api/products").param("series", "Galaxy Z")).andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].slug").value("test-fold"));
        mvc.perform(get("/api/products").param("q", "foldable")).andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/products").param("q", "nothing-matches")).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/products/test-fold")).andExpect(status().isOk())
                .andExpect(jsonPath("$.variants", hasSize(2)))
                .andExpect(jsonPath("$.storages[0]").value("256GB"))
                .andExpect(jsonPath("$.highlights").isArray());
        mvc.perform(get("/api/products/unknown")).andExpect(status().isNotFound())
                .andExpect(jsonPath("$.error.code").value("not_found"));
    }

    @Test
    void cartAddUpdateRemoveAndLimits() throws Exception {
        Cookie s = register("cart@example.com");
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-256-BLK\",\"quantity\":2}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items[0].productName").value("Test Phone S"))
                .andExpect(jsonPath("$.items[0].lineTotal").value(2 * 7999900))
                .andExpect(jsonPath("$.total").value(2 * 7999900))
                .andExpect(jsonPath("$.itemCount").value(2))
                .andExpect(jsonPath("$.currency").value("INR"));
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-256-BLK\",\"quantity\":4}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.error.code").value("quantity_limit"));
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-512-BLK\",\"quantity\":4}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("insufficient_stock"));
        mvc.perform(web(patch("/api/cart/items/TS-256-BLK"), s, "{\"quantity\":5}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.total").value(5 * 7999900));
        mvc.perform(web(delete("/api/cart/items/TS-256-BLK"), s, null))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items", hasSize(0))).andExpect(jsonPath("$.total").value(0));
    }

    @Test
    void outOfStockVariantIsRejected() throws Exception {
        Cookie s = register("oos@example.com");
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TZ-512-SLV\",\"quantity\":1}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.error.code").value("out_of_stock"));
    }

    @Test
    void guestCartMergeAddsClampsAndSkips() throws Exception {
        Cookie s = register("merge@example.com");
        mvc.perform(web(post("/api/cart/items"), s, "{\"sku\":\"TS-256-BLK\",\"quantity\":2}")).andExpect(status().isOk());
        mvc.perform(web(post("/api/cart/merge"), s, "{\"items\":[{\"sku\":\"TS-256-BLK\",\"quantity\":2},"
                        + "{\"sku\":\"TS-512-BLK\",\"quantity\":5},{\"sku\":\"TZ-512-SLV\",\"quantity\":1},{\"sku\":\"NOPE\",\"quantity\":1}]}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items", hasSize(2)))
                .andExpect(jsonPath("$.items[0].sku").value("TS-256-BLK"))
                .andExpect(jsonPath("$.items[0].quantity").value(4))
                .andExpect(jsonPath("$.items[1].sku").value("TS-512-BLK"))
                .andExpect(jsonPath("$.items[1].quantity").value(3)) // clamped to stock
                .andExpect(jsonPath("$.total").value(4 * 7999900 + 3 * 8999900));
    }
}
