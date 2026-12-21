package com.payflow.merchant.crypto;

import java.net.URI;
import java.util.Locale;

/** Web-origin helpers (scheme://host[:port]) for redirect allow-lists and webhook URLs. */
public final class Origins {
    private Origins() {}

    /** Origin of an absolute http(s) URL, or null if it is not one. Default ports are dropped. */
    public static String originOf(String url) {
        if (url == null || url.isBlank()) return null;
        try {
            URI u = new URI(url.trim());
            String scheme = u.getScheme() == null ? null : u.getScheme().toLowerCase(Locale.ROOT);
            if (!"http".equals(scheme) && !"https".equals(scheme)) return null;
            if (u.getHost() == null || u.getRawUserInfo() != null) return null;
            int port = u.getPort();
            boolean defaultPort = port == -1 || ("http".equals(scheme) && port == 80) || ("https".equals(scheme) && port == 443);
            return scheme + "://" + u.getHost().toLowerCase(Locale.ROOT) + (defaultPort ? "" : ":" + port);
        } catch (Exception e) {
            return null;
        }
    }

    /** Accepts only a bare origin (no path other than "/", no query/fragment); returns normalised form or null. */
    public static String normaliseOrigin(String value) {
        if (value == null) return null;
        try {
            URI u = new URI(value.trim());
            String path = u.getRawPath();
            if ((path != null && !path.isEmpty() && !"/".equals(path)) || u.getRawQuery() != null || u.getRawFragment() != null) return null;
        } catch (Exception e) {
            return null;
        }
        return originOf(value);
    }

    public static boolean isHttpUrl(String url) { return originOf(url) != null; }
}
