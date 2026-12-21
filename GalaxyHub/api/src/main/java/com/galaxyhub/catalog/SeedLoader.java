package com.galaxyhub.catalog;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.List;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.core.io.ClassPathResource;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** Upserts the catalogue from classpath:seed/products.json at startup (GALAXYHUB_SEED=true, default). */
@Component
@ConditionalOnProperty(prefix = "galaxyhub.seed", name = "enabled", havingValue = "true", matchIfMissing = true)
public class SeedLoader implements ApplicationRunner {
    private static final Logger log = LoggerFactory.getLogger(SeedLoader.class);
    private final CatalogRepository repo;
    private final JsonMapper json;

    public SeedLoader(CatalogRepository repo, JsonMapper json) {
        this.repo = repo;
        this.json = json;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) throws Exception {
        try (InputStream in = new ClassPathResource("seed/products.json").getInputStream()) {
            JsonNode root = json.readTree(in);
            int products = 0, variants = 0;
            for (JsonNode p : root.path("products")) {
                List<String> highlights = new ArrayList<>();
                p.path("highlights").forEach(h -> highlights.add(h.asString()));
                long id = repo.upsertProduct(new ProductRow(0, p.path("slug").asString(), p.path("name").asString(),
                        p.path("series").asString(), p.path("tagline").asString(), p.path("description").asString(),
                        highlights, p.path("sortOrder").asInt(0), p.path("active").asBoolean(true)));
                products++;
                for (JsonNode v : p.path("variants")) {
                    repo.upsertVariant(id, v.path("sku").asString(), v.path("colour").asString(), v.path("colourHex").asString(),
                            v.path("storage").asString(), v.path("price").asLong(), v.path("stock").asInt(0),
                            v.path("image").asString(), v.path("active").asBoolean(true));
                    variants++;
                }
            }
            log.info("Catalogue seed applied: {} products, {} variants (existing stock preserved)", products, variants);
        }
    }
}
