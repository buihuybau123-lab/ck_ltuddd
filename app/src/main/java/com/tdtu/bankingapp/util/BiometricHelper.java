package com.tdtu.bankingapp.util;

import android.content.Context;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;
import android.util.Base64;
import androidx.annotation.NonNull;
import androidx.biometric.BiometricManager;
import androidx.biometric.BiometricPrompt;
import androidx.core.content.ContextCompat;
import androidx.fragment.app.FragmentActivity;
import java.nio.charset.StandardCharsets;
import java.security.KeyFactory;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.KeyStore;
import java.security.PrivateKey;
import java.security.PublicKey;
import java.security.Signature;
import java.security.spec.ECGenParameterSpec;
import java.security.spec.X509EncodedKeySpec;
import java.util.UUID;
import java.util.concurrent.Executor;

/**
 * Hardware-backed Biometric helper using AndroidKeyStore ECDSA CryptoObject binding:
 * - Each user account generates a dedicated hardware EC keypair bound to BIOMETRIC_STRONG
 * - Automatically invalidates if OS fingerprints are added or changed (setInvalidatedByBiometricEnrollment)
 * - Verifies signed challenge against Firestore public key on unlock
 */
public final class BiometricHelper {

    private static final String KEYSTORE_PROVIDER = "AndroidKeyStore";
    private static final String KEY_ALIAS_PREFIX = "tdtu_fp_key_";

    public interface SuccessCallback {
        void onSuccess();
    }

    public interface RegistrationSuccessCallback {
        void onRegistered(@NonNull String publicKeyBase64);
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
                return "Cảm biến vân tay sẵn sàng (Bảo mật phần cứng KeyStore).";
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

    /**
     * Generates a fresh ECDSA keypair bound to BIOMETRIC_STRONG for this UID, prompts fingerprint
     * authentication via CryptoObject, signs a challenge to prove live hardware auth, and returns
     * the Base64-encoded X.509 public key to persist on Firestore.
     */
    public static void registerUserFingerprintKey(
            @NonNull FragmentActivity activity,
            @NonNull String uid,
            @NonNull RegistrationSuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        if (!isFingerprintHardwareAvailable(activity)) {
            onError.onError(getFingerprintStatusMessage(activity));
            return;
        }
        try {
            String alias = KEY_ALIAS_PREFIX + uid;
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias);
            }

            KeyPairGenerator kpg = KeyPairGenerator.getInstance(KeyProperties.KEY_ALGORITHM_EC, KEYSTORE_PROVIDER);
            KeyGenParameterSpec spec = new KeyGenParameterSpec.Builder(
                    alias,
                    KeyProperties.PURPOSE_SIGN | KeyProperties.PURPOSE_VERIFY
            )
                    .setAlgorithmParameterSpec(new ECGenParameterSpec("secp256r1"))
                    .setDigests(KeyProperties.DIGEST_SHA256)
                    .setUserAuthenticationRequired(true)
                    .setInvalidatedByBiometricEnrollment(true)
                    .build();
            kpg.initialize(spec);
            KeyPair kp = kpg.generateKeyPair();

            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(kp.getPrivate());
            byte[] challenge = ("TDTU_REG:" + uid + ":" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);
            String publicKeyBase64 = Base64.encodeToString(kp.getPublic().getEncoded(), Base64.NO_WRAP);

            BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                    .setTitle("Đăng ký Vân tay TDTU Banking")
                    .setSubtitle("Chạm cảm biến vân tay để khóa chữ ký bảo mật riêng cho tài khoản này")
                    .setNegativeButtonText("Hủy")
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .build();

            runCryptoPrompt(activity, promptInfo, signature, challenge, publicKeyBase64,
                    () -> onSuccess.onRegistered(publicKeyBase64), onError);
        } catch (Exception e) {
            onError.onError("Không thể khởi tạo khóa vân tay phần cứng: " + e.getMessage());
        }
    }

    /**
     * Verifies user fingerprint via AndroidKeyStore CryptoObject and confirms the signed
     * challenge matches the account's stored public key in Firestore.
     */
    public static void authenticateUserFingerprint(
            @NonNull FragmentActivity activity,
            @NonNull String uid,
            @NonNull String expectedPublicKeyBase64,
            @NonNull String title,
            @NonNull String subtitle,
            @NonNull String negativeButtonText,
            @NonNull SuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        if (!isFingerprintHardwareAvailable(activity)) {
            onError.onError(getFingerprintStatusMessage(activity));
            return;
        }
        if (expectedPublicKeyBase64.trim().isEmpty()) {
            onError.onError("Tài khoản chưa liên kết khóa vân tay hợp lệ. Vui lòng đăng nhập mật khẩu và đăng ký lại vân tay.");
            return;
        }
        try {
            String alias = KEY_ALIAS_PREFIX + uid;
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            if (!ks.containsAlias(alias)) {
                onError.onError("Thiết bị này chưa có khóa vân tay của tài khoản. Vui lòng đăng nhập mật khẩu để xác nhận.");
                return;
            }
            PrivateKey privateKey = (PrivateKey) ks.getKey(alias, null);
            if (privateKey == null) {
                onError.onError("Không tìm thấy khóa bảo mật vân tay trên thiết bị.");
                return;
            }

            Signature signature = Signature.getInstance("SHA256withECDSA");
            signature.initSign(privateKey);
            byte[] challenge = ("TDTU_AUTH:" + uid + ":" + UUID.randomUUID()).getBytes(StandardCharsets.UTF_8);

            BiometricPrompt.PromptInfo promptInfo = new BiometricPrompt.PromptInfo.Builder()
                    .setTitle(title)
                    .setSubtitle(subtitle)
                    .setNegativeButtonText(negativeButtonText)
                    .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG)
                    .build();

            runCryptoPrompt(activity, promptInfo, signature, challenge, expectedPublicKeyBase64, onSuccess, onError);
        } catch (KeyPermanentlyInvalidatedException e) {
            onError.onError("Phát hiện dấu vân tay trên máy đã bị thêm/thay đổi! Vui lòng đăng nhập mật khẩu và đăng ký lại vân tay.");
        } catch (Exception e) {
            onError.onError("Lỗi xác thực khóa vân tay: " + e.getMessage());
        }
    }

    public static void clearLocalFingerprintKey(@NonNull String uid) {
        try {
            KeyStore ks = KeyStore.getInstance(KEYSTORE_PROVIDER);
            ks.load(null);
            String alias = KEY_ALIAS_PREFIX + uid;
            if (ks.containsAlias(alias)) {
                ks.deleteEntry(alias);
            }
        } catch (Exception ignored) {
        }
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
                onError.onError("Sinh trắc học không khớp, vui lòng thử lại");
            }
        };
        new BiometricPrompt(activity, executor, callback).authenticate(promptInfo);
    }

    private static void runCryptoPrompt(
            @NonNull FragmentActivity activity,
            @NonNull BiometricPrompt.PromptInfo promptInfo,
            @NonNull Signature signature,
            @NonNull byte[] challenge,
            @NonNull String expectedPublicKeyBase64,
            @NonNull SuccessCallback onSuccess,
            @NonNull ErrorCallback onError
    ) {
        Executor executor = ContextCompat.getMainExecutor(activity);
        BiometricPrompt.AuthenticationCallback callback = new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(@NonNull BiometricPrompt.AuthenticationResult result) {
                super.onAuthenticationSucceeded(result);
                try {
                    BiometricPrompt.CryptoObject crypto = result.getCryptoObject();
                    Signature sig = crypto != null ? crypto.getSignature() : null;
                    if (sig == null) {
                        onError.onError("Thiếu chữ ký phần cứng CryptoObject");
                        return;
                    }
                    sig.update(challenge);
                    byte[] signedBytes = sig.sign();

                    byte[] pubBytes = Base64.decode(expectedPublicKeyBase64, Base64.NO_WRAP);
                    PublicKey pubKey = KeyFactory.getInstance("EC")
                            .generatePublic(new X509EncodedKeySpec(pubBytes));
                    Signature verifier = Signature.getInstance("SHA256withECDSA");
                    verifier.initVerify(pubKey);
                    verifier.update(challenge);
                    if (verifier.verify(signedBytes)) {
                        onSuccess.onSuccess();
                    } else {
                        onError.onError("Chữ ký vân tay không khớp với tài khoản đã đăng ký!");
                    }
                } catch (Exception e) {
                    onError.onError("Không thể xác minh chữ ký vân tay: " + e.getMessage());
                }
            }

            @Override
            public void onAuthenticationError(int errorCode, @NonNull CharSequence errString) {
                super.onAuthenticationError(errorCode, errString);
                onError.onError(errString.toString());
            }

            @Override
            public void onAuthenticationFailed() {
                super.onAuthenticationFailed();
                onError.onError("Vân tay không khớp dấu vân tay đã cài! Vui lòng thử ngón tay đúng.");
            }
        };
        new BiometricPrompt(activity, executor, callback).authenticate(
                promptInfo,
                new BiometricPrompt.CryptoObject(signature)
        );
    }
}
