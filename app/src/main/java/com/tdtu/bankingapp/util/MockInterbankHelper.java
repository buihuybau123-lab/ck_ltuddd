package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Simulated NAPAS 24/7 interbank directory & QR payload parser for realistic mock interbank transfers.
 */
public final class MockInterbankHelper {

    public static final String INTERNAL_BANK_NAME = "TDTU Bank";
    public static final double INTERBANK_FEE_VND = 11_000.0;

    public static final class PartnerBank {
        private final String displayName;
        private final String shortCode;
        private final String sampleAccount;

        public PartnerBank(@NonNull String displayName, @NonNull String shortCode, @NonNull String sampleAccount) {
            this.displayName = displayName;
            this.shortCode = shortCode;
            this.sampleAccount = sampleAccount;
        }

        @NonNull public String getDisplayName() { return displayName; }
        @NonNull public String getShortCode() { return shortCode; }
        @NonNull public String getSampleAccount() { return sampleAccount; }
    }

    public static final class InterbankRecipient {
        private final String bankName;
        private final String bankCode;
        private final String accountNumber;
        private final String fullName;
        private final boolean presetSample;

        public InterbankRecipient(
                @NonNull String bankName,
                @NonNull String bankCode,
                @NonNull String accountNumber,
                @NonNull String fullName,
                boolean presetSample
        ) {
            this.bankName = bankName;
            this.bankCode = bankCode;
            this.accountNumber = accountNumber;
            this.fullName = fullName;
            this.presetSample = presetSample;
        }

        @NonNull public String getBankName() { return bankName; }
        @NonNull public String getBankCode() { return bankCode; }
        @NonNull public String getAccountNumber() { return accountNumber; }
        @NonNull public String getFullName() { return fullName; }
        public boolean isPresetSample() { return presetSample; }
    }

    public static final class QrTransferPayload {
        private final String accountNumber;
        private final String bankName;
        @Nullable private final String recipientHint;

        public QrTransferPayload(
                @NonNull String accountNumber,
                @NonNull String bankName,
                @Nullable String recipientHint
        ) {
            this.accountNumber = accountNumber;
            this.bankName = bankName;
            this.recipientHint = recipientHint;
        }

        @NonNull public String getAccountNumber() { return accountNumber; }
        @NonNull public String getBankName() { return bankName; }
        @Nullable public String getRecipientHint() { return recipientHint; }
    }

    private static final List<PartnerBank> PARTNER_BANKS = Collections.unmodifiableList(Arrays.asList(
            new PartnerBank("Vietcombank", "VCB", "1012345678"),
            new PartnerBank("BIDV", "BIDV", "3141000888"),
            new PartnerBank("Techcombank", "TCB", "1903344556"),
            new PartnerBank("MB Bank", "MB", "0987654321"),
            new PartnerBank("VPBank", "VPB", "2233445566"),
            new PartnerBank("ACB", "ACB", "88664422"),
            new PartnerBank("Sacombank", "STB", "060012345678")
    ));

    private static final Map<String, PartnerBank> BY_NAME_OR_CODE = new LinkedHashMap<>();
    private static final Map<String, String> SEEDED_RECIPIENTS = new HashMap<>();

    private static final String[] MOCK_LAST_NAMES = new String[]{
            "NGUYEN", "TRAN", "LE", "PHAM", "HOANG", "HUYNH", "PHAN", "VU", "VO", "DANG"
    };
    private static final String[] MOCK_MIDDLE_NAMES = new String[]{
            "VAN", "THI", "MINH", "QUOC", "GIA", "HOANG", "NGOC", "ANH", "DUC", "THANH"
    };
    private static final String[] MOCK_FIRST_NAMES = new String[]{
            "TUAN", "LINH", "NAM", "HUONG", "KHANH", "TRANG", "BAO", "VY", "PHUC", "THAO"
    };

    static {
        for (PartnerBank b : PARTNER_BANKS) {
            BY_NAME_OR_CODE.put(b.displayName.toUpperCase(Locale.ROOT), b);
            BY_NAME_OR_CODE.put(b.shortCode.toUpperCase(Locale.ROOT), b);
        }
        SEEDED_RECIPIENTS.put("Vietcombank:1012345678", "NGUYEN MINH TUAN");
        SEEDED_RECIPIENTS.put("BIDV:3141000888", "TRAN THI BICH NGOC");
        SEEDED_RECIPIENTS.put("Techcombank:1903344556", "LE HOANG NAM");
        SEEDED_RECIPIENTS.put("MB Bank:0987654321", "PHAM QUOC KHANH");
        SEEDED_RECIPIENTS.put("VPBank:2233445566", "VO THI MAI ANH");
        SEEDED_RECIPIENTS.put("ACB:88664422", "HOANG GIA BAO");
        SEEDED_RECIPIENTS.put("Sacombank:060012345678", "DANG THUY LINH");
    }

    private MockInterbankHelper() {
    }

    @NonNull
    public static List<PartnerBank> getPartnerBanks() {
        return PARTNER_BANKS;
    }

    @NonNull
    public static List<String> getAllBankSelectorNames() {
        return Arrays.asList(
                INTERNAL_BANK_NAME,
                "Vietcombank",
                "BIDV",
                "Techcombank",
                "MB Bank",
                "VPBank",
                "ACB",
                "Sacombank"
        );
    }

    public static double calculateFee(@Nullable String bankName) {
        if (bankName == null || bankName.trim().equalsIgnoreCase(INTERNAL_BANK_NAME)) {
            return 0.0;
        }
        return INTERBANK_FEE_VND;
    }

    @Nullable
    public static PartnerBank findPartnerBank(@Nullable String bankNameOrCode) {
        if (bankNameOrCode == null) {
            return null;
        }
        String key = bankNameOrCode.trim().toUpperCase(Locale.ROOT);
        PartnerBank direct = BY_NAME_OR_CODE.get(key);
        if (direct != null) {
            return direct;
        }
        if ("MBBANK".equals(key)) {
            return BY_NAME_OR_CODE.get("MB");
        }
        return null;
    }

    @Nullable
    public static String getSampleAccountForBank(@Nullable String bankName) {
        PartnerBank bank = findPartnerBank(bankName);
        return bank != null ? bank.getSampleAccount() : null;
    }

    /**
     * Looks up a simulated external bank recipient via mock NAPAS 24/7 directory.
     * Returns null when the bank is unknown, account length is outside 8-16 digits, or blocked test patterns are used.
     */
    @Nullable
    public static InterbankRecipient lookupAccount(@Nullable String accountNumber, @Nullable String bankName) {
        PartnerBank bank = findPartnerBank(bankName);
        if (bank == null || accountNumber == null) {
            return null;
        }
        String clean = accountNumber.trim().replace(" ", "");
        if (clean.length() < 8 || clean.length() > 16 || !isAllDigits(clean)) {
            return null;
        }
        // Reserve repeated 0s / 9s as invalid/closed external accounts for negative testing
        if (isRepeatedChar(clean, '0') || isRepeatedChar(clean, '9')) {
            return null;
        }

        String seedKey = bank.getDisplayName() + ":" + clean;
        String seeded = SEEDED_RECIPIENTS.get(seedKey);
        if (seeded != null) {
            return new InterbankRecipient(bank.getDisplayName(), bank.getShortCode(), clean, seeded, true);
        }

        int hash = Math.abs((seedKey).hashCode());
        String last = MOCK_LAST_NAMES[hash % MOCK_LAST_NAMES.length];
        String middle = MOCK_MIDDLE_NAMES[(hash / 11) % MOCK_MIDDLE_NAMES.length];
        String first = MOCK_FIRST_NAMES[(hash / 101) % MOCK_FIRST_NAMES.length];
        return new InterbankRecipient(
                bank.getDisplayName(),
                bank.getShortCode(),
                clean,
                last + " " + middle + " " + first,
                false
        );
    }

    @NonNull
    public static QrTransferPayload parseQrContent(@Nullable String rawInput) {
        String raw = rawInput == null ? "" : rawInput.trim();
        if (raw.startsWith("TDTUBANK|")) {
            String[] parts = raw.split("\\|");
            String acc = parts.length > 1 ? parts[1].trim() : "";
            String hint = parts.length > 2 && !parts[2].trim().isEmpty() ? parts[2].trim() : null;
            return new QrTransferPayload(acc, INTERNAL_BANK_NAME, hint);
        }
        if (raw.startsWith("INTERBANK|") || raw.startsWith("VIETQR|")) {
            String[] parts = raw.split("\\|");
            String bankRaw = parts.length > 1 ? parts[1].trim() : "";
            PartnerBank partner = findPartnerBank(bankRaw);
            String resolvedBank = partner != null ? partner.getDisplayName() : INTERNAL_BANK_NAME;
            String acc = parts.length > 2 ? parts[2].trim() : "";
            String hint = parts.length > 3 && !parts[3].trim().isEmpty() ? parts[3].trim() : null;
            return new QrTransferPayload(acc, resolvedBank, hint);
        }
        StringBuilder digits = new StringBuilder();
        for (int i = 0; i < raw.length(); i++) {
            char ch = raw.charAt(i);
            if (Character.isDigit(ch)) {
                digits.append(ch);
            }
        }
        String fallbackAcc = digits.length() > 0 ? digits.toString() : raw;
        return new QrTransferPayload(fallbackAcc, INTERNAL_BANK_NAME, null);
    }

    @NonNull
    public static String buildNapasReference(@NonNull String txId) {
        String clean = txId.replace("-", "").toUpperCase(Locale.ROOT);
        String tail = clean.length() > 8 ? clean.substring(0, 8) : clean;
        return "NAPAS247-" + tail;
    }

    private static boolean isAllDigits(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isRepeatedChar(@NonNull String s, char ch) {
        for (int i = 0; i < s.length(); i++) {
            if (s.charAt(i) != ch) {
                return false;
            }
        }
        return !s.isEmpty();
    }
}
