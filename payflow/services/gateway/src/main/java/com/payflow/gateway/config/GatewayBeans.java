package com.payflow.gateway.config;

import com.payflow.gateway.auth.ApiKeyVerifier;
import com.payflow.gateway.auth.JwtVerifier;
import com.payflow.gateway.ratelimit.TokenBucketRateLimiter;
import com.payflow.gateway.web.EdgeFilter;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;

import java.net.http.HttpClient;
import java.time.Clock;

@Configuration
public class GatewayBeans {

    public GatewayBeans(GatewayProperties props) {
        if (props.internalToken() == null || props.internalToken().isBlank()) {
            throw new IllegalStateException("PAYFLOW_INTERNAL_TOKEN must be configured for the gateway");
        }
        for (String svc : new String[]{"merchant", "payment", "ledger", "analytics", "fraud"}) {
            if (!props.services().containsKey(svc)) throw new IllegalStateException("gateway.services." + svc + " must be configured");
        }
    }

    @Bean
    public Clock clock() { return Clock.systemUTC(); }

    @Bean
    public HttpClient downstreamHttpClient(GatewayProperties props) {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(props.connectTimeout())
                .followRedirects(HttpClient.Redirect.NEVER)
                .build();
    }

    @Bean
    public JwtVerifier jwtVerifier(GatewayProperties props, Clock clock) {
        return new JwtVerifier(props.jwtSecret(), clock);
    }

    @Bean
    public ApiKeyVerifier apiKeyVerifier(HttpClient http, GatewayProperties props) {
        return new ApiKeyVerifier(http, props.services().get("merchant"), props.internalToken(), props.apiKeyCacheTtl(),
                props.readTimeout(), System::nanoTime);
    }

    /** 120/min per API key or user (and per IP for anonymous calls). */
    @Bean
    public TokenBucketRateLimiter generalRateLimiter(GatewayProperties props) {
        return new TokenBucketRateLimiter(props.rateLimitPerMinute(), System::nanoTime);
    }

    /** 10/min per IP for login and register. */
    @Bean
    public TokenBucketRateLimiter authRateLimiter(GatewayProperties props) {
        return new TokenBucketRateLimiter(props.authRateLimitPerMinute(), System::nanoTime);
    }

    @Bean
    public FilterRegistrationBean<EdgeFilter> edgeFilter(GatewayProperties props) {
        FilterRegistrationBean<EdgeFilter> reg = new FilterRegistrationBean<>(new EdgeFilter(props.corsAllowedOrigins()));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 20);
        reg.addUrlPatterns("/*");
        return reg;
    }
}
