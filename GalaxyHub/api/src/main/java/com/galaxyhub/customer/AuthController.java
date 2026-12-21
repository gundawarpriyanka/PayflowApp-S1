package com.galaxyhub.customer;

import jakarta.validation.Valid;

import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import com.galaxyhub.auth.AuthCustomer;
import com.galaxyhub.auth.JwtService;
import com.galaxyhub.auth.SessionCookies;
import com.galaxyhub.customer.CustomerDtos.CustomerResponse;
import com.galaxyhub.customer.CustomerDtos.LoginRequest;
import com.galaxyhub.customer.CustomerDtos.RegisterRequest;

@RestController
@RequestMapping("/api/auth")
public class AuthController {
    private final CustomerService service;
    private final JwtService jwt;
    private final SessionCookies cookies;

    public AuthController(CustomerService service, JwtService jwt, SessionCookies cookies) {
        this.service = service;
        this.jwt = jwt;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    public ResponseEntity<CustomerResponse> register(@Valid @RequestBody RegisterRequest req) {
        Customer c = service.register(req);
        return withSession(HttpStatus.CREATED, c);
    }

    @PostMapping("/login")
    public ResponseEntity<CustomerResponse> login(@Valid @RequestBody LoginRequest req) {
        return withSession(HttpStatus.OK, service.login(req.email(), req.password()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }

    @GetMapping("/me")
    public CustomerResponse me(AuthCustomer auth) {
        return CustomerResponse.of(service.get(auth.id()));
    }

    private ResponseEntity<CustomerResponse> withSession(HttpStatus status, Customer c) {
        String token = jwt.issue(c.getId(), c.getCustomerRef(), c.getEmail());
        return ResponseEntity.status(status)
                .header(HttpHeaders.SET_COOKIE, cookies.create(token, jwt.ttl()).toString())
                .body(CustomerResponse.of(c));
    }
}
