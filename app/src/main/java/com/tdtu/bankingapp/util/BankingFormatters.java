package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.security.SecureRandom;
import java.util.Locale;

/**
 * Pure Java formatting and OTP generation utilities used across Customer and Officer flows.
 */
public final class BankingFormatters {

    private static final SecureRandom RANDOM = new SecureRandom();

    private BankingFormatters() {
    }

    @NonNull
    public static String formatVnd(double amount) {
        return String.format(Locale.US, "%,.0f ₫", amount);
    }

    @NonNull
    public static String formatCompactVnd(double amount) {
        if (amount >= 1_000_000.0) {
            return String.format(Locale.US, "%.1fM", amount / 1_000_000.0);
        }
        if (amount >= 1_000.0) {
            return ((int) (amount / 1_000.0)) + "K";
        }
        return ((int) amount) + "₫";
    }

    @NonNull
    public static String formatShortVnd(double amount) {
        if (amount >= 1_000_000_000.0) {
            return String.format(Locale.US, "%.2f tỷ", amount / 1_000_000_000.0);
        }
        if (amount >= 1_000_000.0) {
            return String.format(Locale.US, "%.1f tr", amount / 1_000_000.0);
        }
        if (amount > 0.0) {
            return formatVnd(amount);
        }
        return "0 ₫";
    }

    @NonNull
    public static String maskAccountNumber(@Nullable String accountNumber) {
        if (accountNumber == null) {
            return "";
        }
        if (accountNumber.length() > 4) {
            return "**** **** " + accountNumber.substring(accountNumber.length() - 4);
        }
        return accountNumber;
    }

    @NonNull
    public static String generateOtp() {
        int code = 100000 + RANDOM.nextInt(900000);
        return String.valueOf(code);
    }
}
