package com.tdtu.bankingapp.util;

import android.content.Context;
import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import java.util.concurrent.Executor;

/**
 * Biometric authentication helper supporting:
 * - Strong fingerprint registration and app-unlock verification
 * - Device biometric/credential fallback unlock
 */
public final class BiometricHelper {

    public interface SuccessCallback {
        void onSuccess();
    }

    public interface ErrorCallback {
        void onError(@NonNull String message);
    }

    private BiometricHelper() {
    }

    public static boolean isFingerprintHardwareAvailable(@NonNull Context context) {
        BiometricManager manager = BiometricManager.from(context);
        return manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                == BiometricManager.BIOMETRIC_SUCCESS;
    }

    @NonNull
    public static String getFingerprintStatusMessage(@NonNull Context context) {
        BiometricManager manager = BiometricManager.from(context);
        int code = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        switch (code) {
            case BiometricManager.BIOMETRIC_SUCCESS:
                return "Thiết bị đã cài đặt Vân tay / Sinh trắc học mạnh, sẵn sàng đăng ký.";
            case BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED:
                return "Thiết bị chưa có vân tay. Hãy vào Cài đặt -> Bảo mật -> Vân tay để thêm dấu vân tay trước.";
            case BiometricManager.BIOMETRIC_ERROR_NO_HARDWARE:
                return "Thiết bị không có cảm biến vân tay phần cứng.";
            case BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE:
                return "Cảm biến vân tay hiện tạm thời không khả dụng.";
            default:
                return "Sinh trắc học hiện chưa sẵn sàng trên thiết bị.";
        }
    }

    public static boolean canAuthenticate(@NonNull Context context) {
        BiometricManager manager = BiometricManager.from(context);
        return manager.canAuthenticate(
                BiometricManager.Authenticators.BIOMETRIC_STRONG
                        | BiometricManager.Authenticators.BIOMETRIC_WEAK
                        | BiometricManager.Authenticators.DEVICE_CREDENTIAL
        ) == BiometricManager.BIOMETRIC_SUCCESS;
    }

    public static void authenticateFingerprint(
            @NonNull FragmentActivity activity,
            @NonNull String title,
            @NonNull String subtitle,
            @NonNull String negativeButtonText,
            @NonNull SuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        BiometricManager manager = BiometricManager.from(activity);
        int strongStatus = manager.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        if (strongStatus != BiometricManager.BIOMETRIC_SUCCESS) {
            onError.onError(getFingerprintStatusMessage(activity));
            return;
        }
        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setNegativeButtonText(negativeButtonText)
                .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                .build();
        runPrompt(activity, promptInfo, onSuccess, onError);
    }

    public static void authenticate(
            @NonNull FragmentActivity activity,
            @NonNull String title,
            @NonNull String subtitle,
            @NonNull SuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                .setTitle(title)
                .setSubtitle(subtitle)
                .setAllowedAuthenticators(
                        BiometricManager.Authenticators.BIOMETRIC_STRONG
                                | BiometricManager.Authenticators.BIOMETRIC_WEAK
                                | BiometricManager.Authenticators.DEVICE_CREDENTIAL
                )
                .build();
        runPrompt(activity, promptInfo, onSuccess, onError);
    }

    private static void runPrompt(
            @NonNull FragmentActivity activity,
            @NonNull BiometricPrompt.PromptInfo promptInfo,
            @NonNull SuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        Executor executor = ContextCompat.getMainExecutor(activity);
        BiometricPrompt.AuthenticationCallback callback = new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                onSuccess.onSuccess();
            }

            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                onError.onError(errString.toString());
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                onError.onError("Vân tay không khớp, vui lòng thử lại");
            }
        };
        new BiometricPrompt(activity, executor, callback).authenticate(promptInfo);
    }
}
