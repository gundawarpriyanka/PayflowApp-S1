package com.galaxyhub.catalog;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;

import com.galaxyhub.common.ApiException;

@Service
public class CatalogService {
    private final CatalogRepository repo;

    public CatalogService(CatalogRepository repo) { this.repo = repo; }

    public record Colour(String name, String hex) {}
    public record ColourWithImage(String name, String hex, String image) {}

    public record ProductSummary(String slug, String name, String series, String tagline, long fromPrice, String currency,
                                 String image, boolean inStock, List<Colour> colours, List<String> storages) {}

    public record VariantView(String sku, String colour, String colourHex, String storage, long price, int stock,
                              boolean inStock, String image) {}

    public record ProductDetail(String slug, String name, String series, String tagline, String description,
                                List<String> highlights, long fromPrice, String currency, String image, boolean inStock,
                                List<ColourWithImage> colours, List<String> storages, List<VariantView> variants) {}

    public List<ProductSummary> list(String q, String series) {
        String wantSeries = normalizeSeries(series);
        String needle = q == null || q.isBlank() ? null : q.trim().toLowerCase(Locale.ROOT);
        List<ProductRow> products = repo.activeProducts().stream()
                .filter(p -> wantSeries == null || p.series().equals(wantSeries))
                .filter(p -> needle == null || matches(p, needle))
                .toList();
        Map<Long, List<Variant>> byProduct = repo.activeVariantsOfProducts(products.stream().map(ProductRow::id).toList())
                .stream().collect(Collectors.groupingBy(Variant::productId, LinkedHashMap::new, Collectors.toList()));
        List<ProductSummary> out = new ArrayList<>();
        for (ProductRow p : products) {
            List<Variant> vs = byProduct.getOrDefault(p.id(), List.of());
            if (vs.isEmpty()) continue;
            Map<String, Colour> colours = new LinkedHashMap<>();
            vs.forEach(v -> colours.putIfAbsent(v.colour(), new Colour(v.colour(), v.colourHex())));
            out.add(new ProductSummary(p.slug(), p.name(), p.series(), p.tagline(), fromPrice(vs), "INR",
                    defaultImage(vs), vs.stream().anyMatch(v -> v.stock() > 0), List.copyOf(colours.values()), storages(vs)));
        }
        return out;
    }

    public ProductDetail get(String slug) {
        ProductRow p = repo.productBySlug(slug).orElseThrow(() -> ApiException.notFound("Product not found"));
        List<Variant> vs = repo.activeVariantsOfProducts(List.of(p.id()));
        if (vs.isEmpty()) throw ApiException.notFound("Product not found");
        Map<String, ColourWithImage> colours = new LinkedHashMap<>();
        vs.forEach(v -> colours.putIfAbsent(v.colour(), new ColourWithImage(v.colour(), v.colourHex(), v.image())));
        List<String> storages = storages(vs);
        List<VariantView> variants = vs.stream()
                .sorted(Comparator.comparing((Variant v) -> new ArrayList<>(colours.keySet()).indexOf(v.colour()))
                        .thenComparing(v -> storages.indexOf(v.storage())))
                .map(v -> new VariantView(v.sku(), v.colour(), v.colourHex(), v.storage(), v.price(), v.stock(), v.stock() > 0, v.image()))
                .toList();
        return new ProductDetail(p.slug(), p.name(), p.series(), p.tagline(), p.description(), p.highlights(),
                fromPrice(vs), "INR", defaultImage(vs), vs.stream().anyMatch(v -> v.stock() > 0),
                List.copyOf(colours.values()), storages, variants);
    }

    private static boolean matches(ProductRow p, String needle) {
        String hay = String.join(" ", p.name(), p.series(), p.slug().replace('-', ' '),
                p.tagline() == null ? "" : p.tagline(), p.description() == null ? "" : p.description()).toLowerCase(Locale.ROOT);
        for (String token : needle.split("\\s+")) {
            if (!hay.contains(token)) return false;
        }
        return true;
    }

    /** Accepts "Galaxy S", "galaxy-s", "S", "Galaxy Z", "z" ... */
    static String normalizeSeries(String s) {
        if (s == null || s.isBlank()) return null;
        String k = s.trim().toLowerCase(Locale.ROOT).replace("galaxy", "").replaceAll("[^a-z]", "");
        return switch (k) {
            case "s" -> "Galaxy S";
            case "z" -> "Galaxy Z";
            default -> "__none__";
        };
    }

    private static long fromPrice(List<Variant> vs) {
        return vs.stream().mapToLong(Variant::price).min().orElse(0);
    }

    /** Image of the first colour that has stock (else first variant). */
    private static String defaultImage(List<Variant> vs) {
        return vs.stream().filter(v -> v.stock() > 0).findFirst().orElse(vs.get(0)).image();
    }

    /** Storage sizes sorted by capacity (128GB < 256GB < 512GB < 1TB). */
    private static List<String> storages(List<Variant> vs) {
        return new ArrayList<>(vs.stream().map(Variant::storage).collect(Collectors.toCollection(LinkedHashSet::new)))
                .stream().sorted(Comparator.comparingLong(CatalogService::storageBytes)).toList();
    }

    static long storageBytes(String s) {
        String u = s.toUpperCase(Locale.ROOT).trim();
        try {
            if (u.endsWith("TB")) return Long.parseLong(u.replace("TB", "").trim()) * 1024;
            if (u.endsWith("GB")) return Long.parseLong(u.replace("GB", "").trim());
        } catch (NumberFormatException ignored) { }
        return Long.MAX_VALUE;
    }
}
