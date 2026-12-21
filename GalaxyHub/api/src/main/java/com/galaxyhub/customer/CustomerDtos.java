package com.galaxyhub.customer;

import java.time.Instant;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public final class CustomerDtos {
    private CustomerDtos() {}

    public static final String MOBILE_REGEX = "^(\\+?91[ -]?)?[6-9]\\d{4}[ -]?\\d{5}$";
    public static final String PINCODE_REGEX = "^[1-9]\\d{5}$";

    public record RegisterRequest(
            @NotBlank(message = "Name is required") @Size(min = 2, max = 100, message = "Name must be 2-100 characters") String name,
            @NotBlank(message = "Email is required") @Email(message = "Enter a valid email address") @Size(max = 254) String email,
            @NotBlank(message = "Password is required") @Size(min = 8, max = 72, message = "Password must be 8-72 characters") String password,
            @NotBlank(message = "Mobile number is required") @Pattern(regexp = MOBILE_REGEX, message = "Enter a valid 10-digit Indian mobile number") String mobile) {}

    public record LoginRequest(
            @NotBlank(message = "Email is required") String email,
            @NotBlank(message = "Password is required") String password) {}

    public record ProfileUpdateRequest(
            @NotBlank(message = "Name is required") @Size(min = 2, max = 100, message = "Name must be 2-100 characters") String name,
            @Pattern(regexp = MOBILE_REGEX, message = "Enter a valid 10-digit Indian mobile number") String mobile,
            @Size(max = 200, message = "Address line 1 is too long") String addressLine1,
            @Size(max = 200, message = "Address line 2 is too long") String addressLine2,
            @Size(max = 100, message = "City is too long") String city,
            @Size(max = 100, message = "State is too long") String state,
            @Pattern(regexp = PINCODE_REGEX, message = "Enter a valid 6-digit PIN code") String pincode) {}

    public record CustomerResponse(String id, String customerRef, String name, String email, String mobile,
                                   String addressLine1, String addressLine2, String city, String state, String pincode,
                                   Instant createdAt) {
        public static CustomerResponse of(Customer c) {
            return new CustomerResponse(c.getId().toString(), c.getCustomerRef(), c.getName(), c.getEmail(), c.getMobile(),
                    c.getAddressLine1(), c.getAddressLine2(), c.getCity(), c.getState(), c.getPincode(), c.getCreatedAt());
        }
    }

    /** "+91 98765 43210" -> "9876543210" */
    public static String normalizeMobile(String m) {
        if (m == null) return null;
        String d = m.replaceAll("[^0-9]", "");
        if (d.length() == 12 && d.startsWith("91")) d = d.substring(2);
        return d.isEmpty() ? null : d;
    }

    public static String blankToNull(String s) {
        return s == null || s.isBlank() ? null : s.trim();
    }
}
