package com.galaxyhub.customer;

import jakarta.validation.Valid;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.galaxyhub.auth.AuthCustomer;
import com.galaxyhub.customer.CustomerDtos.CustomerResponse;
import com.galaxyhub.customer.CustomerDtos.ProfileUpdateRequest;

@RestController
@RequestMapping("/api/profile")
public class ProfileController {
    private final CustomerService service;

    public ProfileController(CustomerService service) { this.service = service; }

    @GetMapping
    public CustomerResponse get(AuthCustomer auth) {
        return CustomerResponse.of(service.get(auth.id()));
    }

    @PutMapping
    public CustomerResponse update(AuthCustomer auth, @Valid @RequestBody ProfileUpdateRequest req) {
        return CustomerResponse.of(service.updateProfile(auth.id(), req));
    }
}
