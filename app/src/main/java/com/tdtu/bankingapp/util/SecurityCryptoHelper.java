package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

/**
 * Cryptographic helpers for 2-Factor Authentication & eKYC:
 * - Salted SHA-256 hashing for SmartOTP Transaction PIN
 * - Facial geometry vector cosine similarity for high-value eKYC verification
 */
public final class SecurityCryptoHelper {

    private SecurityCryptoHelper() {
    }

    @NonNull
    public static String hashTransactionPin(@NonNull String uid, @NonNull String pin) {
        try {
            String input = uid + ":TDTU_SMART_OTP_V1:" + pin;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(digest.length * 2);
            for (byte b : digest) {
                hex.append(String.format("%02x", b & 0xff));
            }
            return hex.toString();
        } catch (Exception e) {
            throw new IllegalStateException("SHA-256 unavailable", e);
        }
    }

    public static boolean verifyTransactionPin(
            @NonNull String uid,
            @NonNull String pin,
            @NonNull String storedHash
    ) {
        if (storedHash.trim().isEmpty() || pin.length() != 6) {
            return false;
        }
        byte[] computed = hashTransactionPin(uid, pin).getBytes(StandardCharsets.UTF_8);
        byte[] expected = storedHash.getBytes(StandardCharsets.UTF_8);
        return MessageDigest.isEqual(computed, expected);
    }

    public static double cosineSimilarity(@NonNull List<Double> a, @NonNull List<Double> b) {
        if (a.isEmpty() || a.size() != b.size()) {
            return 0.0;
        }
        double dot = 0.0;
        double normA = 0.0;
        double normB = 0.0;
        for (int i = 0; i < a.size(); i++) {
            double va = a.get(i);
            double vb = b.get(i);
            dot += va * vb;
            normA += va * va;
            normB += vb * vb;
        }
        double denom = Math.sqrt(normA) * Math.sqrt(normB);
        return denom == 0.0 ? 0.0 : dot / denom;
    }
}
