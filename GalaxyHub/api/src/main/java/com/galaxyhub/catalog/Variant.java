package com.galaxyhub.catalog;

/** A purchasable product variant (colour + storage) joined with its product. Prices are paise. */
public record Variant(String sku, long productId, String slug, String productName, String colour, String colourHex,
                      String storage, long price, int stock, String image, boolean active) {}
