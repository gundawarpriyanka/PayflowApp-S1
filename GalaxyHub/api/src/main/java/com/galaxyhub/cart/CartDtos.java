package com.galaxyhub.cart;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

public final class CartDtos {
    private CartDtos() {}

    public record AddItemRequest(
            @NotBlank(message = "sku is required") String sku,
            @NotNull(message = "quantity is required") @Min(value = 1, message = "Quantity must be at least 1")
            @Max(value = 5, message = "You can buy at most 5 units of an item") Integer quantity) {}

    public record UpdateItemRequest(
            @NotNull(message = "quantity is required") @Min(value = 0, message = "Quantity cannot be negative")
            @Max(value = 5, message = "You can buy at most 5 units of an item") Integer quantity) {}

    public record MergeItem(@NotBlank String sku, @NotNull Integer quantity) {}

    public record MergeRequest(@NotNull(message = "items is required") @Size(max = 50) List<@Valid MergeItem> items) {}

    public record CartLine(String sku, String productName, String slug, String colour, String storage, String image,
                           long unitPrice, int quantity, long lineTotal, int stock, boolean available) {}

    public record CartResponse(List<CartLine> items, int itemCount, long total, String currency) {}
}
