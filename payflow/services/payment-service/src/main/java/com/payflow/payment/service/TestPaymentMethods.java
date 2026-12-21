package com.payflow.payment.service;

import com.payflow.common.web.ApiException;

import java.time.YearMonth;
import java.time.ZoneOffset;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Test-mode payment method rules. No real payment data is ever stored: the card number and CVC are only read to
 * derive the simulated outcome, then discarded; only the last 4 digits are kept (masked).
 */
public final class TestPaymentMethods {

    public static final Set<String> OUTCOMES = Set.of("SUCCESS", "FAILURE", "PENDING", "TIMEOUT", "CANCELLED");
    public static final Set<String> BANKS = Set.of("HDFC", "ICICI", "SBIN", "AXIS", "KKBK");

    private static final Map<String, String> TEST_UPI = Map.of(
            "success@payflow", "SUCCESS",
            "failure@payflow", "FAILURE",
            "pending@payflow", "PENDING",
            "timeout@payflow", "TIMEOUT");

    private static final Map<String, String> TEST_CARDS = Map.of(
            "4242424242424242", "SUCCESS",
            "4000000000000002", "FAILURE",
            "4000000000000259", "PENDING",
            "4000000000000119", "TIMEOUT");

    private static final Pattern VPA = Pattern.compile("^[A-Za-z0-9._-]{2,64}@[A-Za-z][A-Za-z0-9.-]{1,64}$");
    private static final Pattern EXPIRY = Pattern.compile("^(0[1-9]|1[0-2])\\s*/\\s*(\\d{2}|\\d{4})$");
    private static final Pattern CVC = Pattern.compile("^\\d{3,4}$");

    /** Confirm request. toString() never reveals card data. */
    public record ConfirmRequest(String paymentMethod, String upiId, String cardNumber, String cardExpiry,
                                 String cardCvc, String bankCode, String simulatedOutcome) {
        @Override
        public String toString() {
            return "ConfirmRequest[payment_method=" + paymentMethod + ", bank_code=" + bankCode
                    + ", simulated_outcome=" + simulatedOutcome + ", card=<redacted>, upi=<redacted>]";
        }
    }

    /** The resolved method: masked detail + the simulated outcome. */
    public record Resolved(String method, String detail, String outcome) {}

    private TestPaymentMethods() {}

    public static Resolved resolve(ConfirmRequest r) {
        if (r == null || r.paymentMethod() == null) throw ApiException.badRequest("payment_method is required (UPI, CARD or NETBANKING)");
        String method = r.paymentMethod().trim().toUpperCase(Locale.ROOT);
        String override = null;
        if (r.simulatedOutcome() != null && !r.simulatedOutcome().isBlank()) {
            override = r.simulatedOutcome().trim().toUpperCase(Locale.ROOT);
            if (!OUTCOMES.contains(override)) {
                throw ApiException.badRequest("simulated_outcome must be one of SUCCESS, FAILURE, PENDING, TIMEOUT, CANCELLED");
            }
        }
        Resolved base = switch (method) {
            case "UPI" -> upi(r.upiId());
            case "CARD" -> card(r.cardNumber(), r.cardExpiry(), r.cardCvc());
            case "NETBANKING" -> netbanking(r.bankCode());
            default -> throw ApiException.badRequest("payment_method must be UPI, CARD or NETBANKING");
        };
        return override == null ? base : new Resolved(base.method(), base.detail(), override);
    }

    private static Resolved upi(String upiId) {
        if (upiId == null || !VPA.matcher(upiId.trim()).matches()) {
            throw ApiException.badRequest("upi_id must look like name@bank (test: success@payflow)");
        }
        String vpa = upiId.trim().toLowerCase(Locale.ROOT);
        String outcome = TEST_UPI.get(vpa);
        if (outcome != null) return new Resolved("UPI", vpa, outcome);
        int at = vpa.indexOf('@');
        String masked = vpa.substring(0, Math.min(2, at)) + "•••" + vpa.substring(at);
        return new Resolved("UPI", masked, "SUCCESS");
    }

    private static Resolved card(String number, String expiry, String cvc) {
        if (number == null) throw ApiException.badRequest("card_number is required");
        String digits = number.replaceAll("[\\s-]", "");
        String outcome = TEST_CARDS.get(digits);
        if (outcome == null) throw ApiException.badRequest("Use a PayFlow test card");
        if (expiry == null) throw ApiException.badRequest("card_expiry is required (MM/YY)");
        var m = EXPIRY.matcher(expiry.trim());
        if (!m.matches()) throw ApiException.badRequest("card_expiry must be MM/YY");
        int month = Integer.parseInt(m.group(1));
        int year = Integer.parseInt(m.group(2));
        if (year < 100) year += 2000;
        if (YearMonth.of(year, month).isBefore(YearMonth.now(ZoneOffset.UTC))) throw ApiException.badRequest("card_expiry is in the past");
        if (cvc == null || !CVC.matcher(cvc.trim()).matches()) throw ApiException.badRequest("card_cvc must be 3 or 4 digits");
        // number/cvc go out of scope here: only the last 4 digits survive
        return new Resolved("CARD", "•••• " + digits.substring(digits.length() - 4), outcome);
    }

    private static Resolved netbanking(String bankCode) {
        String code = bankCode == null ? "" : bankCode.trim().toUpperCase(Locale.ROOT);
        if (!BANKS.contains(code)) throw ApiException.badRequest("bank_code must be one of HDFC, ICICI, SBIN, AXIS, KKBK");
        return new Resolved("NETBANKING", code, "SUCCESS");
    }
}
