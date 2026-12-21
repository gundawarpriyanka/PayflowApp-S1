package com.galaxyhub.order;

import java.util.List;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import com.galaxyhub.auth.AuthCustomer;
import com.galaxyhub.order.OrderDtos.CheckoutRequest;
import com.galaxyhub.order.OrderDtos.CheckoutResponse;
import com.galaxyhub.order.OrderDtos.OrderView;

@RestController
public class OrderController {
    private final OrderService service;

    public OrderController(OrderService service) { this.service = service; }

    @PostMapping("/api/checkout")
    public CheckoutResponse checkout(AuthCustomer auth, @Valid @RequestBody CheckoutRequest req) {
        return service.checkout(auth.id(), req);
    }

    @GetMapping("/api/orders")
    public List<OrderView> list(AuthCustomer auth) {
        return service.list(auth.id());
    }

    @GetMapping("/api/orders/{orderId}")
    public OrderView get(AuthCustomer auth, @PathVariable String orderId) {
        return service.get(auth.id(), orderId);
    }

    @PostMapping("/api/orders/{orderId}/retry-payment")
    public CheckoutResponse retry(AuthCustomer auth, @PathVariable String orderId) {
        return service.retryPayment(auth.id(), orderId);
    }
}
