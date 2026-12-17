package com.payflow.merchant.web;

import com.payflow.merchant.config.MerchantProperties;
import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import java.time.Duration;

/** The {@code pf_session} cookie: HttpOnly, SameSite=Lax, Path=/ (Secure only when configured). */
@Component
public class SessionCookies {
    public static final String NAME = "pf_session";
    private final MerchantProperties props;

    public SessionCookies(MerchantProperties props) { this.props = props; }

    public String issue(String jwt, Duration ttl) {
        return ResponseCookie.from(NAME, jwt).httpOnly(true).secure(props.cookieSecure()).sameSite("Lax").path("/").maxAge(ttl).build().toString();
    }

    public String clear() {
        return ResponseCookie.from(NAME, "").httpOnly(true).secure(props.cookieSecure()).sameSite("Lax").path("/").maxAge(0).build().toString();
    }
}
