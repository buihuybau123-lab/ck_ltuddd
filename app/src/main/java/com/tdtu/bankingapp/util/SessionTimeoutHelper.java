package com.tdtu.bankingapp.util;

import android.content.Context;
import android.content.SharedPreferences;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Locale;

/**
 * Pure banking session timeout policy & persisted last-activity timestamp helper.
 * - Background >= 2 minutes (< 10 minutes): lock to SessionCheck unlock screen.
 * - Inactivity / offline >= 10 minutes: force full sign-out to Login screen.
 * - Foreground warning countdown starts 30 seconds before auto sign-out.
 */
public final class SessionTimeoutHelper {

    public static final long BACKGROUND_LOCK_MS = 2L * 60_000L;
    public static final long INACTIVITY_SIGN_OUT_MS = 10L * 60_000L;
    public static final long WARNING_BEFORE_SIGN_OUT_MS = 30_000L;

    private static final String PREFS_NAME = "tdtu_session_guard";
    private static final String KEY_PREFIX = "last_active_ms_";

    public enum TimeoutAction {
        NONE,
        SHOW_WARNING,
        LOCK_TO_SESSION_CHECK,
        SIGN_OUT
    }

    public interface TimestampStore {
        long load(@NonNull String uid);
        void save(@NonNull String uid, long epochMs);
        void remove(@NonNull String uid);
    }

    @Nullable
    private static volatile TimestampStore testStore = null;

    private SessionTimeoutHelper() {
    }

    public static void setTimestampStoreForTest(@Nullable TimestampStore store) {
        testStore = store;
    }

    public static boolean isAuthenticatedRoute(@Nullable String route) {
        if (route == null) {
            return false;
        }
        String clean = route.trim().toLowerCase(Locale.ROOT);
        if (clean.isEmpty()) {
            return false;
        }
        return !clean.startsWith("session_check")
                && !clean.startsWith("login")
                && !clean.startsWith("register");
    }

    @NonNull
    public static TimeoutAction evaluateForegroundTimeout(long elapsedIdleMs, boolean isAuthenticatedRoute) {
        if (!isAuthenticatedRoute || elapsedIdleMs < 0L) {
            return TimeoutAction.NONE;
        }
        if (elapsedIdleMs >= INACTIVITY_SIGN_OUT_MS) {
            return TimeoutAction.SIGN_OUT;
        }
        if (elapsedIdleMs >= (INACTIVITY_SIGN_OUT_MS - WARNING_BEFORE_SIGN_OUT_MS)) {
            return TimeoutAction.SHOW_WARNING;
        }
        return TimeoutAction.NONE;
    }

    @NonNull
    public static TimeoutAction evaluateResumeTimeout(long backgroundElapsedMs, long totalIdleElapsedMs) {
        if (backgroundElapsedMs >= INACTIVITY_SIGN_OUT_MS || totalIdleElapsedMs >= INACTIVITY_SIGN_OUT_MS) {
            return TimeoutAction.SIGN_OUT;
        }
        if (backgroundElapsedMs >= BACKGROUND_LOCK_MS) {
            return TimeoutAction.LOCK_TO_SESSION_CHECK;
        }
        return TimeoutAction.NONE;
    }

    public static boolean isOfflineSessionExpired(long lastActiveWallMs, long nowWallMs) {
        if (lastActiveWallMs <= 0L || nowWallMs <= lastActiveWallMs) {
            return false;
        }
        return (nowWallMs - lastActiveWallMs) >= INACTIVITY_SIGN_OUT_MS;
    }

    public static long remainingSecondsBeforeSignOut(long elapsedIdleMs) {
        long remainingMs = INACTIVITY_SIGN_OUT_MS - elapsedIdleMs;
        if (remainingMs <= 0L) {
            return 0L;
        }
        return (remainingMs + 999L) / 1000L;
    }

    public static void recordActiveWallTime(@Nullable Context context, @Nullable String uid, long nowWallMs) {
        if (uid == null || uid.trim().isEmpty() || nowWallMs <= 0L) {
            return;
        }
        String cleanUid = uid.trim();
        TimestampStore store = testStore;
        if (store != null) {
            store.save(cleanUid, nowWallMs);
            return;
        }
        if (context == null) {
            return;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().putLong(KEY_PREFIX + cleanUid, nowWallMs).apply();
    }

    public static long getLastActiveWallTime(@Nullable Context context, @Nullable String uid) {
        if (uid == null || uid.trim().isEmpty()) {
            return 0L;
        }
        String cleanUid = uid.trim();
        TimestampStore store = testStore;
        if (store != null) {
            return store.load(cleanUid);
        }
        if (context == null) {
            return 0L;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        return prefs.getLong(KEY_PREFIX + cleanUid, 0L);
    }

    public static void clearActiveWallTime(@Nullable Context context, @Nullable String uid) {
        if (uid == null || uid.trim().isEmpty()) {
            return;
        }
        String cleanUid = uid.trim();
        TimestampStore store = testStore;
        if (store != null) {
            store.remove(cleanUid);
            return;
        }
        if (context == null) {
            return;
        }
        SharedPreferences prefs = context.getApplicationContext()
                .getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE);
        prefs.edit().remove(KEY_PREFIX + cleanUid).apply();
    }
}
