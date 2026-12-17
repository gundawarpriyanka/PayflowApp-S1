package com.payflow.merchant.config;

import com.payflow.merchant.crypto.ApiKeyHasher;
import com.payflow.merchant.crypto.JwtService;
import com.payflow.merchant.crypto.SecretCipher;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;

@Configuration
public class SecurityBeans {

    @Bean
    public Clock clock() { return Clock.systemUTC(); }

    @Bean
    public PasswordEncoder passwordEncoder(MerchantProperties props) {
        return new BCryptPasswordEncoder(props.bcryptStrength());
    }

    @Bean
    public JwtService jwtService(MerchantProperties props, Clock clock) {
        return new JwtService(props.jwtSecret(), props.jwtTtl(), clock);
    }

    @Bean
    public ApiKeyHasher apiKeyHasher(MerchantProperties props) {
        return new ApiKeyHasher(props.apiKeyPepper());
    }

    @Bean
    public SecretCipher secretCipher(MerchantProperties props) {
        return new SecretCipher(props.dataKey());
    }
}
