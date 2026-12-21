package com.galaxyhub.auth;

import java.time.Duration;

import jakarta.servlet.http.Cookie;
import jakarta.servlet.http.HttpServletRequest;

import org.springframework.http.ResponseCookie;
import org.springframework.stereotype.Component;

import com.galaxyhub.config.GalaxyHubProperties;

@Component
public class SessionCookies {
    public static final String NAME = "gh_session";
    private final GalaxyHubProperties props;

    public SessionCookies(GalaxyHubProperties props) { this.props = props; }

    public ResponseCookie create(String jwt, Duration maxAge) {
        return ResponseCookie.from(NAME, jwt).httpOnly(true).sameSite("Lax").path("/")
                .secure(props.cookie() != null && props.cookie().secure()).maxAge(maxAge).build();
    }

    public ResponseCookie clear() {
        return ResponseCookie.from(NAME, "").httpOnly(true).sameSite("Lax").path("/")
                .secure(props.cookie() != null && props.cookie().secure()).maxAge(0).build();
    }

    public static String read(HttpServletRequest req) {
        Cookie[] cookies = req.getCookies();
        if (cookies == null) return null;
        for (Cookie c : cookies) {
            if (NAME.equals(c.getName()) && c.getValue() != null && !c.getValue().isBlank()) return c.getValue();
        }
        return null;
    }
}
