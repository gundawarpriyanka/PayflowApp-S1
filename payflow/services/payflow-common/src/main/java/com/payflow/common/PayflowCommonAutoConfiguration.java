package com.payflow.common;

import com.payflow.common.security.InternalTokenFilter;
import com.payflow.common.web.GlobalExceptionHandler;
import com.payflow.common.web.RequestIdFilter;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.core.Ordered;

/**
 * Registers the shared filters and error handler in every PayFlow service that depends on payflow-common.
 * The gateway disables the internal-token filter with {@code payflow.internal-token-filter.enabled=false}
 * because it is the component that ADDS the token.
 */
@AutoConfiguration
@Import(GlobalExceptionHandler.class)
public class PayflowCommonAutoConfiguration {

    @Bean
    public FilterRegistrationBean<RequestIdFilter> requestIdFilter() {
        FilterRegistrationBean<RequestIdFilter> reg = new FilterRegistrationBean<>(new RequestIdFilter());
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE);
        reg.addUrlPatterns("/*");
        return reg;
    }

    @Bean
    @ConditionalOnProperty(name = "payflow.internal-token-filter.enabled", havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<InternalTokenFilter> internalTokenFilter(@Value("${PAYFLOW_INTERNAL_TOKEN:}") String token) {
        FilterRegistrationBean<InternalTokenFilter> reg = new FilterRegistrationBean<>(new InternalTokenFilter(token));
        reg.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        reg.addUrlPatterns("/*");
        return reg;
    }
}
