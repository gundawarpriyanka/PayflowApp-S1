package com.galaxyhub.auth;

import jakarta.servlet.http.HttpServletRequest;

import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import com.galaxyhub.common.ApiException;
import com.galaxyhub.customer.CustomerRepository;

@Component
public class AuthCustomerResolver implements HandlerMethodArgumentResolver {
    private final JwtService jwt;
    private final CustomerRepository customers;

    public AuthCustomerResolver(JwtService jwt, CustomerRepository customers) {
        this.jwt = jwt;
        this.customers = customers;
    }

    @Override
    public boolean supportsParameter(MethodParameter p) {
        return p.getParameterType() == AuthCustomer.class;
    }

    @Override
    public Object resolveArgument(MethodParameter p, ModelAndViewContainer m, NativeWebRequest web, WebDataBinderFactory f) {
        HttpServletRequest req = web.getNativeRequest(HttpServletRequest.class);
        return jwt.verify(req == null ? null : SessionCookies.read(req))
                .filter(customers::existsById)
                .map(AuthCustomer::new)
                .orElseThrow(() -> ApiException.unauthorized("Please sign in to continue"));
    }
}
