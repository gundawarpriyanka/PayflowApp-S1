package com.galaxyhub.catalog;

import java.util.HashSet;
import java.util.Set;

import org.junit.jupiter.api.Test;
import org.springframework.core.io.ClassPathResource;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import static org.assertj.core.api.Assertions.assertThat;

/** Sanity checks on the editable seed catalogue. */
class SeedCatalogueTest {
    @Test
    void seedCatalogueIsValid() throws Exception {
        JsonNode root = JsonMapper.builder().build().readTree(new ClassPathResource("seed/products.json").getInputStream());
        Set<String> slugs = new HashSet<>();
        Set<String> skus = new HashSet<>();
        int outOfStock = 0;
        for (JsonNode p : root.path("products")) {
            slugs.add(p.path("slug").asString());
            assertThat(p.path("series").asString()).isIn("Galaxy S", "Galaxy Z");
            for (JsonNode v : p.path("variants")) {
                assertThat(skus.add(v.path("sku").asString())).as("unique sku").isTrue();
                assertThat(v.path("price").asLong()).isBetween(100L, 100_000_000L);
                assertThat(v.path("colourHex").asString()).matches("#[0-9A-Fa-f]{6}");
                assertThat(v.path("image").asString()).startsWith("/products/" + p.path("slug").asString() + "-").endsWith(".svg");
                if (v.path("stock").asInt() == 0) outOfStock++;
            }
        }
        assertThat(slugs).containsExactlyInAnyOrder("galaxy-s26-ultra", "galaxy-s26-plus", "galaxy-s26", "galaxy-s25-fe",
                "galaxy-z-fold7", "galaxy-z-flip7", "galaxy-z-flip7-fe");
        assertThat(outOfStock).isEqualTo(1);
    }
}
