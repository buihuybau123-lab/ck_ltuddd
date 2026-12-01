package com.tdtu.bankingapp.util;

import android.Manifest;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.content.Context;
import android.content.pm.PackageManager;
import android.os.Build;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.app.NotificationCompat;
import androidx.core.app.NotificationManagerCompat;
import androidx.core.content.ContextCompat;
import com.tdtu.bankingapp.data.model.Transaction;
import com.tdtu.bankingapp.data.model.TransactionType;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Pure Java manager for Android heads-up operation notifications and in-app notification feed.
 */
public final class BankingNotificationHelper {

    public static final String ALERTS_CHANNEL_ID = "tdtu_banking_alerts";
    private static final int MAX_HISTORY = 30;
    private static final AtomicInteger NOTIF_ID = new AtomicInteger(10000);
    private static final List<AppNotification> HISTORY = new ArrayList<>();
    private static final List<Runnable> LISTENERS = new CopyOnWriteArrayList<>();

    public static final class AppNotification {
        private final int id;
        private final String title;
        private final String message;
        private final long timestampMillis;
        private boolean read;

        public AppNotification(int id, @NonNull String title, @NonNull String message, long timestampMillis, boolean read) {
            this.id = id;
            this.title = title;
            this.message = message;
            this.timestampMillis = timestampMillis;
            this.read = read;
        }

        public int getId() { return id; }
        @NonNull public String getTitle() { return title; }
        @NonNull public String getMessage() { return message; }
        public long getTimestampMillis() { return timestampMillis; }
        public boolean isRead() { return read; }
        public void setRead(boolean read) { this.read = read; }

        @NonNull
        public String getFormattedTime() {
            return new SimpleDateFormat("HH:mm • dd/MM/yyyy", Locale.getDefault())
                    .format(new Date(timestampMillis));
        }
    }

    private BankingNotificationHelper() {
    }

    public static boolean hasNotificationPermission(@NonNull Context context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            return ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true;
    }

    public static void addListener(@NonNull Runnable listener) {
        LISTENERS.add(listener);
    }

    public static void removeListener(@NonNull Runnable listener) {
        LISTENERS.remove(listener);
    }

    @NonNull
    public static synchronized List<AppNotification> getHistory() {
        return Collections.unmodifiableList(new ArrayList<>(HISTORY));
    }

    public static synchronized int getUnreadCount() {
        int count = 0;
        for (AppNotification n : HISTORY) {
            if (!n.isRead()) count++;
        }
        return count;
    }

    public static synchronized void markAllRead() {
        for (AppNotification n : HISTORY) {
            n.setRead(true);
        }
        notifyListeners();
    }

    public static synchronized void clearHistory() {
        HISTORY.clear();
        notifyListeners();
    }

    /**
     * Records a notification in the in-app feed (usable both at runtime and in JVM unit tests).
     */
    public static synchronized AppNotification recordInAppNotification(
            @NonNull String title,
            @NonNull String message
    ) {
        AppNotification item = new AppNotification(
                NOTIF_ID.incrementAndGet(),
                title,
                message,
                System.currentTimeMillis(),
                false
        );
        HISTORY.add(0, item);
        if (HISTORY.size() > MAX_HISTORY) {
            HISTORY.remove(HISTORY.size() - 1);
        }
        notifyListeners();
        return item;
    }

    /**
     * Sends a heads-up Android system notification AND records the event in the in-app feed.
     */
    public static void notifyOperationSuccess(
            @Nullable Context context,
            @NonNull String title,
            @NonNull String details
    ) {
        AppNotification item = recordInAppNotification(title, details);
        if (context == null || !hasNotificationPermission(context)) {
            return;
        }

        try {
            NotificationManager manager = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
            if (manager == null) {
                return;
            }
            NotificationChannel channel = new NotificationChannel(
                    ALERTS_CHANNEL_ID,
                    "Thông báo Giao dịch & Thao tác",
                    NotificationManager.IMPORTANCE_HIGH
            );
            channel.setDescription("Thông báo biến động số dư, chuyển khoản và các thao tác thành công");
            channel.enableVibration(true);
            manager.createNotificationChannel(channel);

            Notification notification = new NotificationCompat.Builder(context, ALERTS_CHANNEL_ID)
                    .setSmallIcon(android.R.drawable.ic_dialog_info)
                    .setContentTitle("TDTU Banking • " + title)
                    .setContentText(details)
                    .setStyle(new NotificationCompat.BigTextStyle()
                            .bigText(details + "\nThời gian: " + item.getFormattedTime()))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setDefaults(NotificationCompat.DEFAULT_ALL)
                    .setAutoCancel(true)
                    .build();

            NotificationManagerCompat.from(context).notify(item.getId(), notification);
        } catch (SecurityException ignored) {
        }
    }

    @NonNull
    public static String buildTransferMessage(@NonNull Transaction tx) {
        String recipient = tx.getReceiverName() != null && !tx.getReceiverName().trim().isEmpty()
                ? tx.getReceiverName()
                : tx.getToAccountNumber();
        String feeNote = tx.getFee() > 0.0
                ? " (phí " + BankingFormatters.formatVnd(tx.getFee()) + ")"
                : "";
        return "Đã chuyển -" + BankingFormatters.formatVnd(tx.getAmount())
                + " (" + BankingFormatters.amountToVietnameseWords(tx.getAmount()) + ")"
                + feeNote
                + " đến " + recipient + " (" + tx.getToBankName() + ").";
    }

    @NonNull
    public static String buildIncomingMoneyMessage(@NonNull Transaction tx) {
        String amountStr = BankingFormatters.formatVnd(tx.getAmount());
        String wordsStr = BankingFormatters.amountToVietnameseWords(tx.getAmount());
        String destAcc = tx.getToAccountNumber() != null && !tx.getToAccountNumber().trim().isEmpty()
                ? tx.getToAccountNumber()
                : "tài khoản";
        String desc = tx.getDescription() != null ? tx.getDescription().trim() : "";

        if (tx.toType() == TransactionType.DEPOSIT) {
            return "TK " + destAcc + " vừa nhận +" + amountStr + " (" + wordsStr + ")"
                    + (desc.isEmpty() ? "." : " • " + desc);
        }

        String sender = tx.getSenderName() != null && !tx.getSenderName().trim().isEmpty()
                ? tx.getSenderName()
                : (tx.getFromAccountNumber() != null && !tx.getFromAccountNumber().trim().isEmpty()
                        ? "TK " + tx.getFromAccountNumber()
                        : "tài khoản khác");
        return "Nhận +" + amountStr + " (" + wordsStr + ") từ " + sender
                + " vào TK " + destAcc
                + (desc.isEmpty() ? "." : " • ND: " + desc);
    }

    public static void notifyIncomingMoney(@Nullable Context context, @NonNull Transaction tx) {
        String title = tx.toType() == TransactionType.DEPOSIT
                ? "Nhận tiền nạp vào tài khoản"
                : "Nhận tiền chuyển khoản";
        notifyOperationSuccess(context, title, buildIncomingMoneyMessage(tx));
    }

    private static volatile long selfDepositSuppressUntilMs = 0L;

    public static void markRecentSelfDepositWindow(long durationMs) {
        selfDepositSuppressUntilMs = System.currentTimeMillis() + durationMs;
    }

    public static boolean isInSelfDepositWindow() {
        return System.currentTimeMillis() <= selfDepositSuppressUntilMs;
    }

    public static void notifyTransactionSuccess(@Nullable Context context, @NonNull Transaction tx) {
        TransactionType type = tx.toType();
        if (type == TransactionType.TRANSFER) {
            notifyOperationSuccess(context, "Chuyển khoản thành công", buildTransferMessage(tx));
        } else if (type == TransactionType.PHONE_TOPUP) {
            notifyOperationSuccess(
                    context,
                    "Nạp điện thoại thành công",
                    "Đã thanh toán -" + BankingFormatters.formatVnd(tx.getAmount())
                            + " (" + BankingFormatters.amountToVietnameseWords(tx.getAmount()) + ") • "
                            + tx.getDescription()
            );
        } else if (type == TransactionType.BILL_PAYMENT) {
            notifyOperationSuccess(
                    context,
                    "Thanh toán hóa đơn thành công",
                    "Đã thanh toán -" + BankingFormatters.formatVnd(tx.getAmount())
                            + " (" + BankingFormatters.amountToVietnameseWords(tx.getAmount()) + ") • "
                            + tx.getDescription()
            );
        } else {
            notifyOperationSuccess(
                    context,
                    "Giao dịch thành công",
                    tx.getDescription() + " (" + BankingFormatters.formatVnd(tx.getAmount())
                            + " - " + BankingFormatters.amountToVietnameseWords(tx.getAmount()) + ")"
            );
        }
    }

    private static void notifyListeners() {
        for (Runnable listener : LISTENERS) {
            try {
                listener.run();
            } catch (Exception ignored) {
            }
        }
    }
}
