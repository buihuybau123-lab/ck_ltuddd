package com.tdtu.bankingapp.util;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import okhttp3.MediaType;
import okhttp3.OkHttpClient;
import okhttp3.Request;
import okhttp3.RequestBody;
import okhttp3.Response;
import org.json.JSONObject;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

/**
 * Pure Java out-of-band OTP delivery service (Email webhook + optional local Notification + anti-spam limiter).
 */
public final class OtpDeliveryService {

    public static final long OTP_COOLDOWN_MS = 60_000L;
    private static final String CHANNEL_ID = "tdtu_banking_otp";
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
    public static String deliverOtpBlocking(
            @NonNull Context context,
            @NonNull String email,
            @NonNull String otpCode,
            @NonNull String amountText
    ) {
        return deliverOtpBlocking(context, email, otpCode, amountText, true).getNotice();
    }

    @NonNull
    public static OtpDeliveryResult deliverOtpBlocking(
            @NonNull Context context,
            @NonNull String email,
            @NonNull String otpCode,
            @NonNull String amountText,
            boolean allowDeviceNotification
    ) {
        String cleanEmail = email.trim();
        boolean sentViaEmail = false;
        if (!EMAIL_WEBHOOK_URL.trim().isEmpty() && !cleanEmail.isEmpty() && cleanEmail.contains("@")) {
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

        if (!allowDeviceNotification) {
            if (sentViaEmail) {
                return new OtpDeliveryResult(
                        true,
                        "Đã gửi mã OTP về Email khách hàng (" + cleanEmail + "). Yêu cầu khách kiểm tra hộp thư (không gửi về máy nhân viên)."
                );
            }
            return new OtpDeliveryResult(
                    false,
                    "Không gửi được OTP về Email " + (cleanEmail.isEmpty() ? "(trống)" : cleanEmail)
                            + ". Vui lòng kiểm tra kết nối mạng hoặc email khách hàng."
            );
        }

        boolean notified = showOtpNotification(context, otpCode, amountText);
        if (sentViaEmail) {
            return new OtpDeliveryResult(true, "Đã gửi mã OTP về Email " + cleanEmail);
        }
        if (notified) {
            return new OtpDeliveryResult(true, "Đã gửi mã OTP về Thanh thông báo thiết bị (kéo thanh trạng thái xuống để xem)");
        }
        return new OtpDeliveryResult(false, "Vui lòng cấp quyền Thông báo hoặc kiểm tra Email " + cleanEmail);
    }

    private static boolean showOtpNotification(
            @NonNull Context context,
            @NonNull String otpCode,
            @NonNull String amountText
    ) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            int perm = ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS);
            if (perm != PackageManager.PERMISSION_GRANTED) {
                return false;
            }
        }

        NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (manager == null) {
            return false;
        }
        NotificationChannel channel = new NotificationChannel(
                CHANNEL_ID,
                "Mã xác thực OTP",
                NotificationManager.IMPORTANCE_HIGH
        );
        channel.setDescription("Nhận mã OTP xác thực giao dịch ngân hàng");
        channel.enableVibration(true);
        manager.createNotificationChannel(channel);

        Notification notification = new NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle("TDTU Banking • Mã OTP: " + otpCode)
                .setContentText("Xác thực giao dịch " + amountText + ". Mã có hiệu lực trong 60 giây.")
                .setStyle(new NotificationCompat.BigTextStyle()
                        .bigText("Mã OTP của bạn là: " + otpCode + "\nGiao dịch: " + amountText
                                + "\nHiệu lực 60 giây. Không chia sẻ mã cho người khác."))
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .setDefaults(NotificationCompat.DEFAULT_ALL)
                .setAutoCancel(true)
                .build();

        try {
            NotificationManagerCompat.from(context).notify(9001, notification);
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
