package com.galaxyhub.catalog;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.simple.JdbcClient;
import org.springframework.stereotype.Repository;

import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

/** Catalogue + stock access via plain SQL (atomic stock updates, jsonb highlights). */
@Repository
public class CatalogRepository {
    private static final String VARIANT_SELECT = """
            select v.sku, v.product_id, p.slug, p.name as product_name, v.colour, v.colour_hex, v.storage, v.price,
                   v.stock, v.image, (v.active and p.active) as active
            from shop.product_variants v join shop.products p on p.id = v.product_id
            """;

    private final JdbcClient jdbc;
    private final JsonMapper json;
    private final RowMapper<ProductRow> productMapper = this::product;
    private static final RowMapper<Variant> VARIANT = CatalogRepository::variant;

    public CatalogRepository(JdbcClient jdbc, JsonMapper json) {
        this.jdbc = jdbc;
        this.json = json;
    }

    public List<ProductRow> activeProducts() {
        return jdbc.sql("select * from shop.products where active order by sort_order, name").query(productMapper).list();
    }

    public Optional<ProductRow> productBySlug(String slug) {
        return jdbc.sql("select * from shop.products where slug = :slug and active").param("slug", slug).query(productMapper).optional();
    }

    public List<Variant> activeVariantsOfProducts(Collection<Long> productIds) {
        if (productIds.isEmpty()) return List.of();
        return jdbc.sql(VARIANT_SELECT + " where v.product_id in (:ids) and v.active and p.active order by v.product_id, v.price, v.colour")
                .param("ids", productIds).query(VARIANT).list();
    }

    public Optional<Variant> variant(String sku) {
        return jdbc.sql(VARIANT_SELECT + " where v.sku = :sku").param("sku", sku).query(VARIANT).optional();
    }

    public List<Variant> variants(Collection<String> skus) {
        if (skus.isEmpty()) return List.of();
        return jdbc.sql(VARIANT_SELECT + " where v.sku in (:skus)").param("skus", skus).query(VARIANT).list();
    }

    /** Atomically takes stock; false if not enough is left. */
    public boolean decrementStock(String sku, int qty) {
        return jdbc.sql("update shop.product_variants set stock = stock - :q where sku = :sku and stock >= :q")
                .param("q", qty).param("sku", sku).update() == 1;
    }

    public void incrementStock(String sku, int qty) {
        jdbc.sql("update shop.product_variants set stock = stock + :q where sku = :sku").param("q", qty).param("sku", sku).update();
    }

    /** Used only when a payment succeeds after its reservation was already released: never goes below 0. */
    public void forceDecrementStock(String sku, int qty) {
        jdbc.sql("update shop.product_variants set stock = greatest(stock - :q, 0) where sku = :sku").param("q", qty).param("sku", sku).update();
    }

    public long upsertProduct(ProductRow p) {
        return jdbc.sql("""
                insert into shop.products(slug, name, series, tagline, description, highlights, sort_order, active)
                values (:slug, :name, :series, :tagline, :description, cast(:highlights as jsonb), :sortOrder, :active)
                on conflict (slug) do update set name = excluded.name, series = excluded.series, tagline = excluded.tagline,
                    description = excluded.description, highlights = excluded.highlights, sort_order = excluded.sort_order,
                    active = excluded.active
                returning id
                """)
                .param("slug", p.slug()).param("name", p.name()).param("series", p.series()).param("tagline", p.tagline())
                .param("description", p.description()).param("highlights", json.writeValueAsString(p.highlights()))
                .param("sortOrder", p.sortOrder()).param("active", p.active())
                .query(Long.class).single();
    }

    /** Upsert by sku; an existing row keeps its current stock. Returns true if inserted. */
    public void upsertVariant(long productId, String sku, String colour, String hex, String storage, long price, int stock, String image, boolean active) {
        jdbc.sql("""
                insert into shop.product_variants(sku, product_id, colour, colour_hex, storage, price, stock, image, active)
                values (:sku, :pid, :colour, :hex, :storage, :price, :stock, :image, :active)
                on conflict (sku) do update set product_id = excluded.product_id, colour = excluded.colour,
                    colour_hex = excluded.colour_hex, storage = excluded.storage, price = excluded.price,
                    image = excluded.image, active = excluded.active
                """)
                .param("sku", sku).param("pid", productId).param("colour", colour).param("hex", hex).param("storage", storage)
                .param("price", price).param("stock", stock).param("image", image).param("active", active).update();
    }

    private ProductRow product(ResultSet rs, int n) throws SQLException {
        List<String> highlights = json.readValue(rs.getString("highlights"), new TypeReference<List<String>>() {});
        return new ProductRow(rs.getLong("id"), rs.getString("slug"), rs.getString("name"), rs.getString("series"),
                rs.getString("tagline"), rs.getString("description"), highlights, rs.getInt("sort_order"), rs.getBoolean("active"));
    }

    private static Variant variant(ResultSet rs, int n) throws SQLException {
        return new Variant(rs.getString("sku"), rs.getLong("product_id"), rs.getString("slug"), rs.getString("product_name"),
                rs.getString("colour"), rs.getString("colour_hex"), rs.getString("storage"), rs.getLong("price"),
                rs.getInt("stock"), rs.getString("image"), rs.getBoolean("active"));
    }
}
