package com.tdtu.bankingapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.annotation.VisibleForTesting;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

/**
 * Cryptographic helpers for 2-Factor Authentication & eKYC:
 * - Strong SmartOTP PIN policy (blocks repeated / sequential weak PINs)
 * - Salted SHA-256 hashing for SmartOTP unlock PIN
 * - Device-bound Soft-Token seed storage & HMAC-SHA256 dynamic 30s SmartOTP generation/verification
 * - Facial geometry vector cosine similarity for high-value eKYC verification
 */
public final class SecurityCryptoHelper {

    public static final int SMART_OTP_STEP_SECONDS = 30;
    public static final int MAX_PIN_ATTEMPTS = 5;

    private static final String PREFS_NAME = "tdtu_smartotp_device_store";
    private static final String KEY_PREFIX = "smartotp_dev_";
    private static final SecureRandom SECURE_RANDOM = new SecureRandom();

    public interface DeviceSeedStore {
        @Nullable String load(@NonNull String uid);
        void save(@NonNull String uid, @NonNull String serialized);
        void remove(@NonNull String uid);
    }

    public static final class DeviceCredentials {
        @NonNull private final String deviceId;
        @NonNull private final String secretHex;

        public DeviceCredentials(@NonNull String deviceId, @NonNull String secretHex) {
            this.deviceId = deviceId;
            this.secretHex = secretHex;
        }

        @NonNull public String getDeviceId() { return deviceId; }
        @NonNull public String getSecretHex() { return secretHex; }
    }

    public static final class SmartOtpToken {
        @NonNull private final String code;
        private final long expiresAtEpochSeconds;
        private final int remainingSeconds;

        public SmartOtpToken(@NonNull String code, long expiresAtEpochSeconds, int remainingSeconds) {
            this.code = code;
            this.expiresAtEpochSeconds = expiresAtEpochSeconds;
            this.remainingSeconds = remainingSeconds;
        }

        @NonNull public String getCode() { return code; }
        public long getExpiresAtEpochSeconds() { return expiresAtEpochSeconds; }
        public int getRemainingSeconds() { return remainingSeconds; }

        @NonNull
        public String getSpacedCode() {
            if (code.length() == 6) {
                return code.substring(0, 3) + " " + code.substring(3);
            }
            return code;
        }
    }

    @Nullable private static DeviceSeedStore customSeedStoreForTest = null;

    private SecurityCryptoHelper() {
    }

    @VisibleForTesting
    public static synchronized void setDeviceSeedStoreForTest(@Nullable DeviceSeedStore store) {
        customSeedStoreForTest = store;
    }

    @Nullable
    public static String validateSmartOtpPinFormat(@Nullable String pin) {
        return validateSmartOtpPinFormat(pin, null);
    }

    @Nullable
    public static String validateSmartOtpPinFormat(@Nullable String newPin, @Nullable String currentPin) {
        if (newPin == null || newPin.length() != 6) {
            return "Mã PIN SmartOTP phải gồm đúng 6 chữ số";
        }
        for (int i = 0; i < 6; i++) {
            if (!Character.isDigit(newPin.charAt(i))) {
                return "Mã PIN SmartOTP chỉ được chứa chữ số";
            }
        }
        boolean allEqual = true;
        for (int i = 1; i < 6; i++) {
            if (newPin.charAt(i) != newPin.charAt(0)) {
                allEqual = false;
                break;
            }
        }
        if (allEqual) {
            return "Mã PIN không được dùng 6 chữ số giống nhau (VD: 000000, 111111)";
        }
        boolean sequentialAsc = true;
        boolean sequentialDesc = true;
        for (int i = 1; i < 6; i++) {
            int diff = newPin.charAt(i) - newPin.charAt(i - 1);
            if (diff != 1) sequentialAsc = false;
            if (diff != -1) sequentialDesc = false;
        }
        if (sequentialAsc || sequentialDesc) {
            return "Mã PIN không được dùng dãy số liên tiếp (VD: 123456, 654321)";
        }
        boolean ababPattern = newPin.charAt(0) == newPin.charAt(2)
                && newPin.charAt(2) == newPin.charAt(4)
                && newPin.charAt(1) == newPin.charAt(3)
                && newPin.charAt(3) == newPin.charAt(5);
        boolean aabbccPattern = newPin.charAt(0) == newPin.charAt(1)
                && newPin.charAt(2) == newPin.charAt(3)
                && newPin.charAt(4) == newPin.charAt(5);
        boolean abcabcPattern = newPin.substring(0, 3).equals(newPin.substring(3, 6));
        if (ababPattern || aabbccPattern || abcabcPattern) {
            return "Mã PIN quá đơn giản (tránh lặp cặp hoặc lặp cụm số)";
        }
        if (currentPin != null && !currentPin.isEmpty() && newPin.equals(currentPin)) {
            return "Mã PIN mới phải khác mã PIN hiện tại";
        }
        return null;
    }

    @NonNull
    public static String hashTransactionPin(@NonNull String uid, @NonNull String pin) {
        try {
            String input = uid + ":TDTU_SMART_OTP_V1:" + pin;
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(input.getBytes(StandardCharsets.UTF_8));
            return bytesToHex(digest);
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

    @NonNull
    public static DeviceCredentials enrollLocalSmartOtpDevice(
            @Nullable Context context,
            @NonNull String uid
    ) {
        String deviceId = "DEV-" + UUID.randomUUID().toString().replace("-", "")
                .substring(0, 12).toUpperCase(Locale.ROOT);
        byte[] secretBytes = new byte[32];
        SECURE_RANDOM.nextBytes(secretBytes);
        String secretHex = bytesToHex(secretBytes);
        DeviceCredentials creds = new DeviceCredentials(deviceId, secretHex);
        String serialized = deviceId + "|" + secretHex;
        DeviceSeedStore store = customSeedStoreForTest;
        if (store != null) {
            store.save(uid, serialized);
        } else if (context != null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().putString(KEY_PREFIX + uid, serialized).apply();
        }
        return creds;
    }

    @Nullable
    public static DeviceCredentials getLocalSmartOtpDevice(
            @Nullable Context context,
            @NonNull String uid
    ) {
        if (uid.trim().isEmpty()) {
            return null;
        }
        String raw = null;
        DeviceSeedStore store = customSeedStoreForTest;
        if (store != null) {
            raw = store.load(uid);
        } else if (context != null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            raw = prefs.getString(KEY_PREFIX + uid, null);
        }
        if (raw == null) {
            return null;
        }
        int sep = raw.indexOf('|');
        if (sep <= 0 || sep >= raw.length() - 1) {
            return null;
        }
        return new DeviceCredentials(raw.substring(0, sep), raw.substring(sep + 1));
    }

    public static void clearLocalSmartOtpDevice(@Nullable Context context, @NonNull String uid) {
        DeviceSeedStore store = customSeedStoreForTest;
        if (store != null) {
            store.remove(uid);
        } else if (context != null) {
            SharedPreferences prefs = context.getApplicationContext()
                    .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
            prefs.edit().remove(KEY_PREFIX + uid).apply();
        }
    }

    public static boolean isSmartOtpBoundToThisDevice(
            @Nullable Context context,
            @NonNull String uid,
            @Nullable String remoteDeviceId
    ) {
        if (remoteDeviceId == null || remoteDeviceId.trim().isEmpty()) {
            return false;
        }
        DeviceCredentials local = getLocalSmartOtpDevice(context, uid);
        return local != null
                && !local.getSecretHex().isEmpty()
                && local.getDeviceId().equals(remoteDeviceId.trim());
    }

    @NonNull
    public static SmartOtpToken generateDynamicSmartOtp(
            @NonNull String uid,
            @NonNull String secretHex,
            @NonNull String pin,
            double amount,
            @NonNull String targetInfo,
            long epochSeconds
    ) {
        long safeEpoch = Math.max(0L, epochSeconds);
        long step = safeEpoch / SMART_OTP_STEP_SECONDS;
        String code = computeHotpForStep(uid, secretHex, pin, amount, targetInfo, step);
        int remaining = (int) (SMART_OTP_STEP_SECONDS - (safeEpoch % SMART_OTP_STEP_SECONDS));
        long expiresAt = (step + 1L) * SMART_OTP_STEP_SECONDS;
        return new SmartOtpToken(code, expiresAt, remaining);
    }

    public static boolean verifyDynamicSmartOtp(
            @NonNull String uid,
            @NonNull String secretHex,
            @NonNull String pin,
            double amount,
            @NonNull String targetInfo,
            @NonNull String inputCode,
            long epochSeconds
    ) {
        if (inputCode.length() != 6 || secretHex.trim().isEmpty() || pin.length() != 6) {
            return false;
        }
        long safeEpoch = Math.max(0L, epochSeconds);
        long currentStep = safeEpoch / SMART_OTP_STEP_SECONDS;
        byte[] inputBytes = inputCode.getBytes(StandardCharsets.UTF_8);
        for (long offset = 0L; offset <= 1L; offset++) {
            long candidateStep = Math.max(0L, currentStep - offset);
            String expected = computeHotpForStep(uid, secretHex, pin, amount, targetInfo, candidateStep);
            if (MessageDigest.isEqual(inputBytes, expected.getBytes(StandardCharsets.UTF_8))) {
                return true;
            }
        }
        return false;
    }

    @NonNull
    private static String computeHotpForStep(
            @NonNull String uid,
            @NonNull String secretHex,
            @NonNull String pin,
            double amount,
            @NonNull String targetInfo,
            long timeStep
    ) {
        try {
            long roundedAmount = Math.round(Math.max(0.0, amount));
            String keyMaterial = secretHex + ":" + pin;
            String message = uid.trim() + ":" + timeStep + ":" + roundedAmount + ":" + targetInfo.trim();
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(keyMaterial.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            byte[] hmac = mac.doFinal(message.getBytes(StandardCharsets.UTF_8));
            int offset = hmac[hmac.length - 1] & 0x0f;
            int binary = ((hmac[offset] & 0x7f) << 24)
                    | ((hmac[offset + 1] & 0xff) << 16)
                    | ((hmac[offset + 2] & 0xff) << 8)
                    | (hmac[offset + 3] & 0xff);
            int otp = binary % 1_000_000;
            return String.format(Locale.US, "%06d", otp);
        } catch (Exception e) {
            throw new IllegalStateException("HmacSHA256 unavailable", e);
        }
    }

    @NonNull
    private static String bytesToHex(@NonNull byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(String.format("%02x", b & 0xff));
        }
        return hex.toString();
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
