package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

/**
 * Evaluates and enforces strong password complexity rules:
 * - Minimum 8 characters
 * - At least 1 uppercase letter, 1 lowercase letter, 1 digit, and 1 special character
 */
public final class PasswordStrengthHelper {

    public static final class PasswordStrengthResult {
        private final boolean minLength;
        private final boolean uppercase;
        private final boolean lowercase;
        private final boolean digit;
        private final boolean specialChar;
        private final int score;

        public PasswordStrengthResult(
                boolean minLength,
                boolean uppercase,
                boolean lowercase,
                boolean digit,
                boolean specialChar
        ) {
            this.minLength = minLength;
            this.uppercase = uppercase;
            this.lowercase = lowercase;
            this.digit = digit;
            this.specialChar = specialChar;
            int s = 0;
            if (minLength) s++;
            if (uppercase) s++;
            if (lowercase) s++;
            if (digit) s++;
            if (specialChar) s++;
            this.score = s;
        }

        public boolean hasMinLength() { return minLength; }
        public boolean hasUppercase() { return uppercase; }
        public boolean hasLowercase() { return lowercase; }
        public boolean hasDigit() { return digit; }
        public boolean hasSpecialChar() { return specialChar; }
        public int getScore() { return score; }
        public boolean isValidStrong() { return score == 5; }
        public float getProgress() { return score / 5.0f; }

        @NonNull
        public String getLevelLabel() {
            switch (score) {
                case 5: return "Mạnh";
                case 4: return "Khá mạnh";
                case 3: return "Trung bình";
                case 2: return "Yếu";
                default: return "Rất yếu";
            }
        }

        @Nullable
        public String getFirstMissingRequirementError() {
            if (!minLength) return "Mật khẩu phải có ít nhất 8 ký tự";
            if (!uppercase) return "Mật khẩu cần có ít nhất 1 chữ cái in hoa (A-Z)";
            if (!lowercase) return "Mật khẩu cần có ít nhất 1 chữ cái thường (a-z)";
            if (!digit) return "Mật khẩu cần có ít nhất 1 chữ số (0-9)";
            if (!specialChar) return "Mật khẩu cần có ít nhất 1 ký tự đặc biệt (VD: @, #, $, !)";
            return null;
        }
    }

    private PasswordStrengthHelper() {
    }

    @NonNull
    public static PasswordStrengthResult evaluate(@Nullable String password) {
        String raw = password != null ? password : "";
        boolean hasMin = raw.length() >= 8;
        boolean hasUpper = false;
        boolean hasLower = false;
        boolean hasDigit = false;
        boolean hasSpecial = false;

        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (Character.isUpperCase(ch)) hasUpper = true;
            else if (Character.isLowerCase(ch)) hasLower = true;
            else if (Character.isDigit(ch)) hasDigit = true;
            else if (!Character.isWhitespace(ch)) hasSpecial = true;
        }

        return new PasswordStrengthResult(hasMin, hasUpper, hasLower, hasDigit, hasSpecial);
    }

    @Nullable
    public static String validateStrongPassword(
            @Nullable String password,
            @Nullable String confirmPassword
    ) {
        PasswordStrengthResult result = evaluate(password);
        String missing = result.getFirstMissingRequirementError();
        if (missing != null) {
            return missing;
        }
        String p = password != null ? password : "";
        String c = confirmPassword != null ? confirmPassword : "";
        if (!p.equals(c)) {
            return "Mật khẩu xác nhận không khớp";
        }
        return null;
    }
}
