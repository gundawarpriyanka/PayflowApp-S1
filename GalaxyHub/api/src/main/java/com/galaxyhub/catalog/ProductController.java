package com.galaxyhub.catalog;

import java.util.List;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/products")
public class ProductController {
    private final CatalogService service;

    public ProductController(CatalogService service) { this.service = service; }

    @GetMapping
    public List<CatalogService.ProductSummary> list(@RequestParam(required = false) String q,
                                                    @RequestParam(required = false) String series) {
        return service.list(q, series);
    }

    @GetMapping("/{slug}")
    public CatalogService.ProductDetail get(@PathVariable String slug) {
        return service.get(slug);
    }
}
