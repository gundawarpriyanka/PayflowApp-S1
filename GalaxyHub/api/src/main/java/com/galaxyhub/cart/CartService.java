package com.galaxyhub.cart;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.galaxyhub.cart.CartDtos.CartLine;
import com.galaxyhub.cart.CartDtos.CartResponse;
import com.galaxyhub.cart.CartDtos.MergeItem;
import com.galaxyhub.catalog.CatalogRepository;
import com.galaxyhub.catalog.Variant;
import com.galaxyhub.common.ApiException;
import com.galaxyhub.config.GalaxyHubProperties;
import com.galaxyhub.order.Pricing;

@Service
public class CartService {
    private final CartItemRepository items;
    private final CatalogRepository catalog;
    private final int maxQty;

    public CartService(CartItemRepository items, CatalogRepository catalog, GalaxyHubProperties props) {
        this.items = items;
        this.catalog = catalog;
        this.maxQty = props.maxQtyPerSku() > 0 ? props.maxQtyPerSku() : 5;
    }

    @Transactional(readOnly = true)
    public CartResponse get(UUID customerId) {
        List<CartItem> rows = items.findByCustomerIdOrderByAddedAtAsc(customerId);
        Map<String, Variant> variants = catalog.variants(rows.stream().map(CartItem::getSku).toList()).stream()
                .collect(Collectors.toMap(Variant::sku, Function.identity()));
        List<CartLine> lines = new ArrayList<>();
        for (CartItem ci : rows) {
            Variant v = variants.get(ci.getSku());
            if (v == null) continue;
            lines.add(new CartLine(v.sku(), v.productName(), v.slug(), v.colour(), v.storage(), v.image(), v.price(),
                    ci.getQuantity(), Pricing.lineTotal(v.price(), ci.getQuantity()), v.stock(),
                    v.active() && v.stock() >= ci.getQuantity()));
        }
        int count = lines.stream().mapToInt(CartLine::quantity).sum();
        long total = Pricing.total(lines.stream().map(l -> new Pricing.Line(l.unitPrice(), l.quantity())).toList());
        return new CartResponse(lines, count, total, "INR");
    }

    @Transactional
    public CartResponse add(UUID customerId, String sku, int quantity) {
        Variant v = purchasable(sku);
        CartItem existing = items.findById(new CartItem.Key(customerId, sku)).orElse(null);
        int newQty = (existing == null ? 0 : existing.getQuantity()) + quantity;
        checkQuantity(v, newQty);
        save(customerId, existing, sku, newQty);
        return get(customerId);
    }

    @Transactional
    public CartResponse update(UUID customerId, String sku, int quantity) {
        CartItem existing = items.findById(new CartItem.Key(customerId, sku))
                .orElseThrow(() -> ApiException.notFound("This item is not in your cart"));
        if (quantity == 0) {
            items.delete(existing);
            items.flush();
        } else {
            checkQuantity(purchasable(sku), quantity);
            existing.setQuantity(quantity);
        }
        return get(customerId);
    }

    @Transactional
    public CartResponse remove(UUID customerId, String sku) {
        items.findById(new CartItem.Key(customerId, sku)).ifPresent(items::delete);
        items.flush();
        return get(customerId);
    }

    /** Merges a guest (localStorage) cart: quantities are added, then clamped to stock and the per-SKU limit. Unknown/out-of-stock SKUs are skipped. */
    @Transactional
    public CartResponse merge(UUID customerId, List<MergeItem> guestItems) {
        for (MergeItem gi : guestItems) {
            if (gi == null || gi.sku() == null || gi.quantity() == null || gi.quantity() <= 0) continue;
            Variant v = catalog.variant(gi.sku()).orElse(null);
            if (v == null || !v.active() || v.stock() <= 0) continue;
            CartItem existing = items.findById(new CartItem.Key(customerId, gi.sku())).orElse(null);
            int wanted = (existing == null ? 0 : existing.getQuantity()) + gi.quantity();
            int qty = Math.min(wanted, Math.min(maxQty, v.stock()));
            if (qty <= 0) continue;
            save(customerId, existing, gi.sku(), qty);
        }
        return get(customerId);
    }

    @Transactional
    public void clear(UUID customerId) {
        items.clear(customerId);
    }

    private void save(UUID customerId, CartItem existing, String sku, int qty) {
        items.touchCart(customerId);
        if (existing == null) {
            items.saveAndFlush(new CartItem(customerId, sku, qty));
        } else {
            existing.setQuantity(qty);
            items.flush();
        }
    }

    private Variant purchasable(String sku) {
        Variant v = catalog.variant(sku).orElseThrow(() -> ApiException.notFound("Product variant not found: " + sku));
        if (!v.active()) throw ApiException.notFound("Product variant not found: " + sku);
        if (v.stock() <= 0) {
            throw ApiException.conflict("out_of_stock", v.productName() + " (" + v.colour() + ", " + v.storage() + ") is out of stock");
        }
        return v;
    }

    private void checkQuantity(Variant v, int qty) {
        if (qty > maxQty) {
            throw ApiException.badRequest("quantity_limit", "You can buy at most " + maxQty + " units of " + v.productName());
        }
        if (qty > v.stock()) {
            throw ApiException.conflict("insufficient_stock", "Only " + v.stock() + " left of " + v.productName()
                    + " (" + v.colour() + ", " + v.storage() + ")");
        }
    }
}
