package com.galaxyhub.order;

import java.util.List;

/** Money maths in integer paise. No tax, no delivery charge: total = sum(unit_price x qty). */
public final class Pricing {
    private Pricing() {}

    public record Line(long unitPrice, int quantity) {}

    public static long lineTotal(long unitPrice, int quantity) {
        if (unitPrice <= 0) throw new IllegalArgumentException("unit price must be > 0");
        if (quantity <= 0) throw new IllegalArgumentException("quantity must be > 0");
        return Math.multiplyExact(unitPrice, quantity);
    }

    public static long total(List<Line> lines) {
        long t = 0;
        for (Line l : lines) t = Math.addExact(t, lineTotal(l.unitPrice(), l.quantity()));
        return t;
    }
}
