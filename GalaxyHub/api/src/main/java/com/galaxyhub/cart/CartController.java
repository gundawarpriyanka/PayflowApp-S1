package com.galaxyhub.cart;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.galaxyhub.auth.AuthCustomer;
import com.galaxyhub.cart.CartDtos.AddItemRequest;
import com.galaxyhub.cart.CartDtos.CartResponse;
import com.galaxyhub.cart.CartDtos.MergeRequest;
import com.galaxyhub.cart.CartDtos.UpdateItemRequest;

@RestController
@RequestMapping("/api/cart")
public class CartController {
    private final CartService service;

    public CartController(CartService service) { this.service = service; }

    @GetMapping
    public CartResponse get(AuthCustomer auth) { return service.get(auth.id()); }

    @PostMapping("/items")
    public CartResponse add(AuthCustomer auth, @Valid @RequestBody AddItemRequest req) {
        return service.add(auth.id(), req.sku().trim(), req.quantity());
    }

    @PatchMapping("/items/{sku}")
    public CartResponse update(AuthCustomer auth, @PathVariable String sku, @Valid @RequestBody UpdateItemRequest req) {
        return service.update(auth.id(), sku, req.quantity());
    }

    @DeleteMapping("/items/{sku}")
    public CartResponse remove(AuthCustomer auth, @PathVariable String sku) { return service.remove(auth.id(), sku); }

    @PostMapping("/merge")
    public CartResponse merge(AuthCustomer auth, @Valid @RequestBody MergeRequest req) {
        return service.merge(auth.id(), req.items());
    }
}
