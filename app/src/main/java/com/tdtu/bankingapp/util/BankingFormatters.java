package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import java.security.SecureRandom;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java formatting and OTP generation utilities used across Customer and Officer flows.
 */
public final class BankingFormatters {

    private static final SecureRandom RANDOM = new SecureRandom();

    private BankingFormatters() {
    }

    @NonNull
    public static String formatVnd(double amount) {
        return String.format(Locale.US, "%,.0f ₫", amount);
    }

    @NonNull
    public static String formatCompactVnd(double amount) {
        if (amount >= 1_000_000.0) {
            return String.format(Locale.US, "%.1fM", amount / 1_000_000.0);
        }
        if (amount >= 1_000.0) {
            return ((int) (amount / 1_000.0)) + "K";
        }
        return ((int) amount) + "₫";
    }

    @NonNull
    public static String formatShortVnd(double amount) {
        if (amount >= 1_000_000_000.0) {
            return String.format(Locale.US, "%.2f tỷ", amount / 1_000_000_000.0);
        }
        if (amount >= 1_000_000.0) {
            return String.format(Locale.US, "%.1f tr", amount / 1_000_000.0);
        }
        if (amount > 0.0) {
            return formatVnd(amount);
        }
        return "0 ₫";
    }

    @NonNull
    public static String maskAccountNumber(@Nullable String accountNumber) {
        if (accountNumber == null) {
            return "";
        }
        if (accountNumber.length() > 4) {
            return "**** **** " + accountNumber.substring(accountNumber.length() - 4);
        }
        return accountNumber;
    }

    private static final String[] VN_DIGITS = {
            "không", "một", "hai", "ba", "bốn", "năm", "sáu", "bảy", "tám", "chín"
    };
    private static final String[] VN_UNITS = {
            "", "nghìn", "triệu", "tỷ", "nghìn tỷ", "triệu tỷ"
    };

    /**
     * Converts a VND monetary amount into standardized Vietnamese currency words.
     */
    @NonNull
    public static String amountToVietnameseWords(double amount) {
        if (Double.isNaN(amount) || Double.isInfinite(amount)) {
            return "Không đồng";
        }
        boolean negative = amount < 0.0;
        long value = Math.round(Math.abs(amount));
        if (value == 0L) {
            return "Không đồng";
        }

        List<Integer> groups = new ArrayList<>();
        long rem = value;
        while (rem > 0L) {
            groups.add((int) (rem % 1000L));
            rem /= 1000L;
        }

        StringBuilder sb = new StringBuilder();
        for (int i = groups.size() - 1; i >= 0; i--) {
            int g = groups.get(i);
            if (g == 0) {
                continue;
            }
            boolean showZeroHundred = i < groups.size() - 1;
            String block = readThreeDigits(g, showZeroHundred);
            if (!block.isEmpty()) {
                if (sb.length() > 0) sb.append(' ');
                sb.append(block);
                if (i < VN_UNITS.length && !VN_UNITS[i].isEmpty()) {
                    sb.append(' ').append(VN_UNITS[i]);
                }
            }
        }

        String text = sb.toString().trim();
        if (text.isEmpty()) {
            return "Không đồng";
        }
        String prefix = negative ? "Âm " : "";
        String combined = prefix + text + " đồng";
        return Character.toUpperCase(combined.charAt(0)) + combined.substring(1);
    }

    private static String readThreeDigits(int number, boolean showZeroHundred) {
        int hundreds = number / 100;
        int tens = (number % 100) / 10;
        int ones = number % 10;

        StringBuilder sb = new StringBuilder();
        if (hundreds > 0 || showZeroHundred) {
            sb.append(VN_DIGITS[hundreds]).append(" trăm");
        }
        if (tens == 0) {
            if (ones > 0) {
                if (hundreds > 0 || showZeroHundred) {
                    sb.append(" linh ").append(VN_DIGITS[ones]);
                } else {
                    sb.append(VN_DIGITS[ones]);
                }
            }
        } else if (tens == 1) {
            if (sb.length() > 0) sb.append(' ');
            sb.append("mười");
            if (ones == 5) {
                sb.append(" lăm");
            } else if (ones > 0) {
                sb.append(' ').append(VN_DIGITS[ones]);
            }
        } else {
            if (sb.length() > 0) sb.append(' ');
            sb.append(VN_DIGITS[tens]).append(" mươi");
            if (ones == 1) {
                sb.append(" mốt");
            } else if (ones == 5) {
                sb.append(" lăm");
            } else if (ones > 0) {
                sb.append(' ').append(VN_DIGITS[ones]);
            }
        }
        return sb.toString().trim();
    }

    @NonNull
    public static String generateOtp() {
        int code = 100000 + RANDOM.nextInt(900000);
        return String.valueOf(code);
    }

    private static final DateTimeFormatter OPENED_DATE_FMT = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    @NonNull
    public static String formatOpenedDate(long openedAtMillis) {
        return formatOpenedDate(openedAtMillis, ZoneId.systemDefault());
    }

    @NonNull
    public static String formatOpenedDate(long openedAtMillis, @NonNull ZoneId zone) {
        if (openedAtMillis <= 0L) {
            return "--";
        }
        LocalDate date = Instant.ofEpochMilli(openedAtMillis).atZone(zone).toLocalDate();
        return OPENED_DATE_FMT.format(date);
    }

    public static long calculateActiveDays(long openedAtMillis, long nowMillis) {
        return calculateActiveDays(openedAtMillis, nowMillis, ZoneId.systemDefault());
    }

    public static long calculateActiveDays(long openedAtMillis, long nowMillis, @NonNull ZoneId zone) {
        if (openedAtMillis <= 0L || nowMillis < openedAtMillis) {
            return 0L;
        }
        LocalDate start = Instant.ofEpochMilli(openedAtMillis).atZone(zone).toLocalDate();
        LocalDate end = Instant.ofEpochMilli(nowMillis).atZone(zone).toLocalDate();
        return Math.max(0L, ChronoUnit.DAYS.between(start, end));
    }

    @NonNull
    public static String formatActiveDaysLabel(long activeDays) {
        if (activeDays <= 0L) {
            return "Hôm nay (0 ngày)";
        }
        return activeDays + " ngày";
    }

    @NonNull
    public static String formatAccountActivityLine(long openedAtMillis, long nowMillis) {
        if (openedAtMillis <= 0L) {
            return "Ngày mở: Chưa ghi nhận";
        }
        long days = calculateActiveDays(openedAtMillis, nowMillis);
        return "Ngày mở: " + formatOpenedDate(openedAtMillis) + " • Hoạt động: " + formatActiveDaysLabel(days);
    }
}
