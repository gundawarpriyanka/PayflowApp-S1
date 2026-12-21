package com.galaxyhub.customer;

import java.util.Locale;
import java.util.UUID;

import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import com.galaxyhub.common.ApiException;
import com.galaxyhub.customer.CustomerDtos.ProfileUpdateRequest;
import com.galaxyhub.customer.CustomerDtos.RegisterRequest;

import static com.galaxyhub.customer.CustomerDtos.blankToNull;
import static com.galaxyhub.customer.CustomerDtos.normalizeMobile;

@Service
public class CustomerService {
    private final CustomerRepository repo;
    private final BCryptPasswordEncoder encoder = new BCryptPasswordEncoder(10);
    /** Used to equalise login timing when the email is unknown. */
    private final String dummyHash = encoder.encode("not-a-real-password");

    public CustomerService(CustomerRepository repo) { this.repo = repo; }

    @Transactional
    public Customer register(RegisterRequest r) {
        String email = r.email().trim().toLowerCase(Locale.ROOT);
        if (repo.existsByEmailIgnoreCase(email)) {
            throw ApiException.conflict("email_taken", "An account with this email already exists. Please sign in.");
        }
        String ref = String.format("GH-CUST-%06d", repo.nextCustomerRefNumber());
        Customer c = new Customer(UUID.randomUUID(), ref, r.name().trim(), email, normalizeMobile(r.mobile()), encoder.encode(r.password()));
        try {
            return repo.saveAndFlush(c);
        } catch (DataIntegrityViolationException e) {
            throw ApiException.conflict("email_taken", "An account with this email already exists. Please sign in.");
        }
    }

    @Transactional(readOnly = true)
    public Customer login(String email, String password) {
        Customer c = repo.findByEmailIgnoreCase(email.trim()).orElse(null);
        if (c == null) {
            encoder.matches(password, dummyHash);
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Incorrect email or password");
        }
        if (!encoder.matches(password, c.getPasswordHash())) {
            throw new ApiException(HttpStatus.UNAUTHORIZED, "invalid_credentials", "Incorrect email or password");
        }
        return c;
    }

    @Transactional(readOnly = true)
    public Customer get(UUID id) {
        return repo.findById(id).orElseThrow(() -> ApiException.unauthorized("Please sign in to continue"));
    }

    @Transactional
    public Customer updateProfile(UUID id, ProfileUpdateRequest r) {
        Customer c = repo.findById(id).orElseThrow(() -> ApiException.unauthorized("Please sign in to continue"));
        c.setName(r.name().trim());
        if (r.mobile() != null && !r.mobile().isBlank()) c.setMobile(normalizeMobile(r.mobile()));
        c.setAddressLine1(blankToNull(r.addressLine1()));
        c.setAddressLine2(blankToNull(r.addressLine2()));
        c.setCity(blankToNull(r.city()));
        c.setState(blankToNull(r.state()));
        c.setPincode(blankToNull(r.pincode()));
        return c;
    }
}
