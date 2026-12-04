package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Pure Java out-of-band Email OTP delivery service + anti-spam limiter.
 * Follows banking security rules: OTP is delivered only to the customer's registered external Email
 * (never shown in local device notifications on the same banking app).
 */
public final class OtpDeliveryService {

    public static final long OTP_COOLDOWN_MS = 60_000L;
    public static final int MAX_OTP_WRONG_ATTEMPTS = 5;
    private static final String EMAIL_WEBHOOK_URL =
            "https://script.google.com/macros/s/AKfycbylSrv1usIj79ViJ0hsLe2BxTfAWeUems-qovRmEJHM039ZlE6elDgflEmODG31_uI0uw/exec";

    private static final OkHttpClient CLIENT = new OkHttpClient.Builder()
            .connectTimeout(10, TimeUnit.SECONDS)
            .readTimeout(10, TimeUnit.SECONDS)
            .build();

    private static final ConcurrentHashMap<String, Long> SESSION_SEND_TIMESTAMPS = new ConcurrentHashMap<>();

    public static final class OtpDeliveryResult {
        private final boolean delivered;
        @NonNull private final String notice;

        public OtpDeliveryResult(boolean delivered, @NonNull String notice) {
            this.delivered = delivered;
            this.notice = notice;
        }

        public boolean isDelivered() { return delivered; }
        @NonNull public String getNotice() { return notice; }
    }

    private OtpDeliveryService() {
    }

    public static boolean isValidEmailAddress(@Nullable String email) {
        if (email == null) {
            return false;
        }
        String clean = email.trim();
        int at = clean.indexOf('@');
        if (at <= 0 || at != clean.lastIndexOf('@') || at == clean.length() - 1) {
            return false;
        }
        String domain = clean.substring(at + 1);
        int dot = domain.indexOf('.');
        return dot > 0 && dot < domain.length() - 1;
    }

    public static synchronized boolean tryAcquireSendSlot(
            @NonNull String sessionKey,
            long nowMillis,
            long cooldownMs
    ) {
        String key = sessionKey.trim();
        if (key.isEmpty()) {
            return true;
        }
        Long lastSent = SESSION_SEND_TIMESTAMPS.get(key);
        if (lastSent != null && (nowMillis - lastSent) < cooldownMs) {
            return false;
        }
        SESSION_SEND_TIMESTAMPS.put(key, nowMillis);
        return true;
    }

    public static synchronized void releaseSendSlot(@NonNull String sessionKey) {
        SESSION_SEND_TIMESTAMPS.remove(sessionKey.trim());
    }

    public static synchronized long getRemainingCooldownSeconds(
            @NonNull String sessionKey,
            long nowMillis,
            long cooldownMs
    ) {
        Long lastSent = SESSION_SEND_TIMESTAMPS.get(sessionKey.trim());
        if (lastSent == null) {
            return 0L;
        }
        long remainingMs = cooldownMs - (nowMillis - lastSent);
        if (remainingMs <= 0L) {
            return 0L;
        }
        return (remainingMs + 999L) / 1000L;
    }

    public static synchronized void clearSendSlotsForTest() {
        SESSION_SEND_TIMESTAMPS.clear();
    }

    @NonNull
    public static OtpDeliveryResult deliverOtpBlocking(
            @NonNull String email,
            @NonNull String otpCode,
            @NonNull String amountText
    ) {
        String cleanEmail = email.trim();
        if (!isValidEmailAddress(cleanEmail)) {
            return new OtpDeliveryResult(
                    false,
                    "Email nhận OTP không hợp lệ. Vui lòng cập nhật Email hoặc dùng tab 'PIN SmartOTP'."
            );
        }

        boolean sentViaEmail = false;
        if (!EMAIL_WEBHOOK_URL.trim().isEmpty()) {
            try {
                JSONObject json = new JSONObject();
                json.put("to", cleanEmail);
                json.put("subject", "TDTU Banking - Mã xác thực OTP giao dịch");
                json.put(
                        "body",
                        "Mã OTP xác thực giao dịch " + amountText + " của bạn là: " + otpCode
                                + " (hiệu lực 60 giây). Tuyệt đối không chia sẻ mã này cho bất kỳ ai."
                );
                RequestBody body = RequestBody.create(
                        json.toString(),
                        MediaType.parse("application/json; charset=utf-8")
                );
                Request req = new Request.Builder()
                        .url(EMAIL_WEBHOOK_URL)
                        .post(body)
                        .build();
                try (Response resp = CLIENT.newCall(req).execute()) {
                    sentViaEmail = resp.isSuccessful();
                }
            } catch (Exception ignored) {
                sentViaEmail = false;
            }
        }

        if (sentViaEmail) {
            return new OtpDeliveryResult(
                    true,
                    "Đã gửi mã OTP về Email " + cleanEmail + ". Vui lòng kiểm tra hộp thư (không hiển thị mã OTP lên thanh thông báo để đảm bảo an toàn 2FA)."
            );
        }

        return new OtpDeliveryResult(
                false,
                "Không gửi được OTP về Email " + cleanEmail
                        + ". Vui lòng kiểm tra kết nối mạng hoặc chuyển sang dùng 'PIN SmartOTP'."
        );
    }
}
