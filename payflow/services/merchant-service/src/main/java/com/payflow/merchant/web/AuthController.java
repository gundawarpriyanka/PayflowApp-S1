package com.payflow.merchant.web;

import com.payflow.common.security.Caller;
import com.payflow.merchant.service.AuthService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.time.Duration;

@RestController
@RequestMapping("/api/v1/auth")
public class AuthController {

    private final AuthService auth;
    private final SessionCookies cookies;

    public AuthController(AuthService auth, SessionCookies cookies) {
        this.auth = auth;
        this.cookies = cookies;
    }

    @PostMapping("/register")
    @ResponseStatus(HttpStatus.CREATED)
    public Dtos.RegisterResponse register(@Valid @RequestBody Dtos.RegisterRequest body) {
        return auth.register(body);
    }

    @PostMapping("/verify-email")
    public Dtos.VerifyEmailResponse verifyEmail(@Valid @RequestBody Dtos.VerifyEmailRequest body) {
        return auth.verifyEmail(body.token());
    }

    @PostMapping("/login")
    public ResponseEntity<Dtos.LoginResponse> login(@Valid @RequestBody Dtos.LoginRequest body) {
        AuthService.LoginResult r = auth.login(body.email(), body.password());
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.issue(r.token(), Duration.ofSeconds(r.expiresInSeconds())))
                .body(new Dtos.LoginResponse(r.token(), "Bearer", r.expiresInSeconds(), r.user()));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear()).build();
    }

    @GetMapping("/me")
    public Dtos.MeResponse me(HttpServletRequest request) {
        return auth.me(Caller.from(request));
    }

    /** Dev-mode only simulated mailbox (public through the gateway because it sits under /auth). */
    @GetMapping("/dev-mailbox")
    public Dtos.DataResponse<Dtos.DevMailView> devMailbox(@RequestParam(required = false) String email) {
        return new Dtos.DataResponse<>(auth.devMailbox(email));
    }
}
