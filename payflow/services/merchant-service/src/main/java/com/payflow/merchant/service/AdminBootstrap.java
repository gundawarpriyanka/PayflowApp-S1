package com.payflow.merchant.service;

import com.payflow.merchant.config.MerchantProperties;
import com.payflow.merchant.domain.Enums;
import com.payflow.merchant.domain.PortalUser;
import com.payflow.merchant.repo.UserRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;

/** Creates the first ADMIN user from ADMIN_BOOTSTRAP_EMAIL / ADMIN_BOOTSTRAP_PASSWORD when none exists. */
@Component
public class AdminBootstrap implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(AdminBootstrap.class);
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final MerchantProperties props;
    private final Clock clock;

    public AdminBootstrap(UserRepository users, PasswordEncoder encoder, MerchantProperties props, Clock clock) {
        this.users = users;
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    @Override
    public void run(ApplicationArguments args) { ensureAdmin(); }

    @Transactional
    public boolean ensureAdmin() {
        if (users.existsByRole(Enums.Role.ADMIN)) return false;
        String email = AuthService.normaliseEmail(props.adminBootstrapEmail());
        String password = props.adminBootstrapPassword();
        if (email == null || email.isBlank() || password == null || password.length() < 8) {
            log.warn("No ADMIN user exists and ADMIN_BOOTSTRAP_EMAIL/ADMIN_BOOTSTRAP_PASSWORD are not usable; skipping bootstrap");
            return false;
        }
        if (users.existsByEmail(email)) {
            log.warn("Cannot bootstrap admin: email {} already belongs to a non-admin user", email);
            return false;
        }
        users.save(new PortalUser(email, encoder.encode(password), "PayFlow Administrator", Enums.Role.ADMIN, null, clock.instant()));
        log.info("Bootstrap ADMIN user created: {}", email);
        return true;
    }
}
