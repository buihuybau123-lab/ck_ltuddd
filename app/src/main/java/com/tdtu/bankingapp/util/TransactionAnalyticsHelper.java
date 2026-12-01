package com.tdtu.bankingapp.util;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import com.tdtu.bankingapp.data.model.Account;
import com.tdtu.bankingapp.data.model.AccountType;
import com.tdtu.bankingapp.data.model.Transaction;
import com.tdtu.bankingapp.data.model.TransactionStatus;
import com.tdtu.bankingapp.data.model.TransactionType;
import com.tdtu.bankingapp.data.model.User;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Pure Java banking analytics, mortgage loan amortization calculator, and officer input validators.
 */
public final class TransactionAnalyticsHelper {

    public enum ExpenseCategory {
        TRANSFER("Chuyển khoản", 0xFF3D5AFEL),
        BILLS_TOPUP("Hóa đơn & ĐT", 0xFFF59E0BL),
        TRAVEL_SHOPPING("Du lịch & Mua sắm", 0xFF10B981L),
        WITHDRAW_OTHER("Rút tiền & Khác", 0xFFEF4444L);

        private final String label;
        private final long colorHex;

        ExpenseCategory(String label, long colorHex) {
            this.label = label;
            this.colorHex = colorHex;
        }

        public String getLabel() { return label; }
        public long getColorHex() { return colorHex; }
    }

    public static final class CategoryAmount {
        private final ExpenseCategory category;
        private final double amount;

        public CategoryAmount(@NonNull ExpenseCategory category, double amount) {
            this.category = category;
            this.amount = amount;
        }

        @NonNull public ExpenseCategory getCategory() { return category; }
        public double getAmount() { return amount; }
    }

    public static final class SpendingStats {
        private final double totalIncoming;
        private final double totalOutgoing;
        private final List<CategoryAmount> categoryTotals;
        private final int transferOutCount;
        private final double transferOutAmount;
        private final int transferInCount;
        private final double transferInAmount;
        private final int depositCount;
        private final double depositAmount;
        private final int withdrawCount;
        private final double withdrawAmount;
        private final int billsTopupCount;
        private final double billsTopupAmount;

        public SpendingStats(double totalIncoming, double totalOutgoing, @NonNull List<CategoryAmount> categoryTotals) {
            this(totalIncoming, totalOutgoing, categoryTotals, 0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0);
        }

        public SpendingStats(
                double totalIncoming,
                double totalOutgoing,
                @NonNull List<CategoryAmount> categoryTotals,
                int transferOutCount,
                double transferOutAmount,
                int transferInCount,
                double transferInAmount,
                int depositCount,
                double depositAmount,
                int withdrawCount,
                double withdrawAmount,
                int billsTopupCount,
                double billsTopupAmount
        ) {
            this.totalIncoming = totalIncoming;
            this.totalOutgoing = totalOutgoing;
            this.categoryTotals = categoryTotals;
            this.transferOutCount = transferOutCount;
            this.transferOutAmount = transferOutAmount;
            this.transferInCount = transferInCount;
            this.transferInAmount = transferInAmount;
            this.depositCount = depositCount;
            this.depositAmount = depositAmount;
            this.withdrawCount = withdrawCount;
            this.withdrawAmount = withdrawAmount;
            this.billsTopupCount = billsTopupCount;
            this.billsTopupAmount = billsTopupAmount;
        }

        public double getTotalIncoming() { return totalIncoming; }
        public double getTotalOutgoing() { return totalOutgoing; }
        @NonNull public List<CategoryAmount> getCategoryTotals() { return categoryTotals; }
        public int getTransferOutCount() { return transferOutCount; }
        public double getTransferOutAmount() { return transferOutAmount; }
        public int getTransferInCount() { return transferInCount; }
        public double getTransferInAmount() { return transferInAmount; }
        public int getTransferTotalCount() { return transferOutCount + transferInCount; }
        public double getTransferTotalAmount() { return transferOutAmount + transferInAmount; }
        public int getDepositCount() { return depositCount; }
        public double getDepositAmount() { return depositAmount; }
        public int getWithdrawCount() { return withdrawCount; }
        public double getWithdrawAmount() { return withdrawAmount; }
        public int getBillsTopupCount() { return billsTopupCount; }
        public double getBillsTopupAmount() { return billsTopupAmount; }
    }

    public static final class OfficerTxSummary {
        private final String label;
        private final int count;
        private final double volume;
        private final long colorHex;

        public OfficerTxSummary(@NonNull String label, int count, double volume, long colorHex) {
            this.label = label;
            this.count = count;
            this.volume = volume;
            this.colorHex = colorHex;
        }

        @NonNull public String getLabel() { return label; }
        public int getCount() { return count; }
        public double getVolume() { return volume; }
        public long getColorHex() { return colorHex; }
    }

    public static final class OfficerBankStats {
        private final int totalCustomers;
        private final int biometricVerifiedCount;
        private final int flagOnlyEkycCount;
        private final int unverifiedEkycCount;
        private final int checkingCount;
        private final int savingCount;
        private final int mortgageCount;
        private final double checkingBalance;
        private final double savingBalance;
        private final double totalLoanPrincipal;
        private final double averageSavingRate;
        private final int successfulTxCount;
        private final double totalTxVolume;
        private final List<OfficerTxSummary> txSummaries;

        public OfficerBankStats(
                int totalCustomers,
                int biometricVerifiedCount,
                int flagOnlyEkycCount,
                int unverifiedEkycCount,
                int checkingCount,
                int savingCount,
                int mortgageCount,
                double checkingBalance,
                double savingBalance,
                double totalLoanPrincipal,
                double averageSavingRate,
                int successfulTxCount,
                double totalTxVolume,
                @NonNull List<OfficerTxSummary> txSummaries
        ) {
            this.totalCustomers = totalCustomers;
            this.biometricVerifiedCount = biometricVerifiedCount;
            this.flagOnlyEkycCount = flagOnlyEkycCount;
            this.unverifiedEkycCount = unverifiedEkycCount;
            this.checkingCount = checkingCount;
            this.savingCount = savingCount;
            this.mortgageCount = mortgageCount;
            this.checkingBalance = checkingBalance;
            this.savingBalance = savingBalance;
            this.totalLoanPrincipal = totalLoanPrincipal;
            this.averageSavingRate = averageSavingRate;
            this.successfulTxCount = successfulTxCount;
            this.totalTxVolume = totalTxVolume;
            this.txSummaries = txSummaries;
        }

        public int getTotalCustomers() { return totalCustomers; }
        public int getBiometricVerifiedCount() { return biometricVerifiedCount; }
        public int getFlagOnlyEkycCount() { return flagOnlyEkycCount; }
        public int getUnverifiedEkycCount() { return unverifiedEkycCount; }
        public int getCheckingCount() { return checkingCount; }
        public int getSavingCount() { return savingCount; }
        public int getMortgageCount() { return mortgageCount; }
        public double getCheckingBalance() { return checkingBalance; }
        public double getSavingBalance() { return savingBalance; }
        public double getTotalLoanPrincipal() { return totalLoanPrincipal; }
        public double getAverageSavingRate() { return averageSavingRate; }
        public int getSuccessfulTxCount() { return successfulTxCount; }
        public double getTotalTxVolume() { return totalTxVolume; }
        @NonNull public List<OfficerTxSummary> getTxSummaries() { return txSummaries; }
        public int getTotalAccounts() { return checkingCount + savingCount + mortgageCount; }
        public double getTotalDepositsBalance() { return checkingBalance + savingBalance; }
        public int getTotalVerifiedEkycCount() { return biometricVerifiedCount + flagOnlyEkycCount; }
    }

    private TransactionAnalyticsHelper() {
    }

    @NonNull
    public static ExpenseCategory classifyExpenseCategory(@NonNull Transaction tx) {
        TransactionType type = tx.toType();
        if (type == TransactionType.TRANSFER) {
            return ExpenseCategory.TRANSFER;
        }
        if (type == TransactionType.PHONE_TOPUP) {
            return ExpenseCategory.BILLS_TOPUP;
        }
        if (type == TransactionType.BILL_PAYMENT) {
            String text = (tx.getToBankName() + " " + tx.getDescription()).toLowerCase(Locale.ROOT);
            if (text.contains("máy bay") || text.contains("cgv") || text.contains("phim")
                    || text.contains("khách sạn") || text.contains("vinpearl")
                    || text.contains("e-commerce") || text.contains("shopee") || text.contains("vnpay")) {
                return ExpenseCategory.TRAVEL_SHOPPING;
            }
            return ExpenseCategory.BILLS_TOPUP;
        }
        return ExpenseCategory.WITHDRAW_OTHER;
    }

    @NonNull
    public static SpendingStats computeSpendingStats(
            @NonNull List<Transaction> transactions,
            @NonNull Set<String> ownedAccountIds
    ) {
        if (ownedAccountIds.isEmpty()) {
            return new SpendingStats(0.0, 0.0, Collections.emptyList());
        }

        // Deduplicate by txId cleanly without dropping distinct empty-id test mocks
        Map<String, Transaction> dedupMap = new LinkedHashMap<>();
        int anonCounter = 0;
        for (Transaction tx : transactions) {
            String key = tx.getTxId() != null && !tx.getTxId().isEmpty()
                    ? tx.getTxId()
                    : "__anon_" + (anonCounter++);
            if (!dedupMap.containsKey(key)) {
                dedupMap.put(key, tx);
            }
        }

        double totalOutgoing = 0.0;
        double totalIncoming = 0.0;
        int transferOutCount = 0;
        double transferOutAmount = 0.0;
        int transferInCount = 0;
        double transferInAmount = 0.0;
        int depositCount = 0;
        double depositAmount = 0.0;
        int withdrawCount = 0;
        double withdrawAmount = 0.0;
        int billsTopupCount = 0;
        double billsTopupAmount = 0.0;
        Map<ExpenseCategory, Double> categorySums = new EnumMap<>(ExpenseCategory.class);

        for (Transaction tx : dedupMap.values()) {
            if (tx.toStatus() == TransactionStatus.FAILED) continue;
            boolean isOutgoing = ownedAccountIds.contains(tx.getFromAccountId());
            boolean isIncoming = ownedAccountIds.contains(tx.getToAccountId());
            TransactionType txType = tx.toType();

            if (isOutgoing) {
                totalOutgoing += tx.getAmount();
                ExpenseCategory cat = classifyExpenseCategory(tx);
                Double cur = categorySums.get(cat);
                categorySums.put(cat, (cur != null ? cur : 0.0) + tx.getAmount());
            }
            if (isIncoming) {
                totalIncoming += tx.getAmount();
            }

            if (txType == TransactionType.TRANSFER) {
                if (isOutgoing) {
                    transferOutCount++;
                    transferOutAmount += tx.getAmount();
                }
                if (isIncoming) {
                    transferInCount++;
                    transferInAmount += tx.getAmount();
                }
            } else if (txType == TransactionType.DEPOSIT && isIncoming) {
                depositCount++;
                depositAmount += tx.getAmount();
            } else if (txType == TransactionType.WITHDRAWAL && isOutgoing) {
                withdrawCount++;
                withdrawAmount += tx.getAmount();
            } else if ((txType == TransactionType.BILL_PAYMENT || txType == TransactionType.PHONE_TOPUP) && isOutgoing) {
                billsTopupCount++;
                billsTopupAmount += tx.getAmount();
            }
        }

        List<CategoryAmount> categoryTotals = new ArrayList<>();
        for (ExpenseCategory cat : ExpenseCategory.values()) {
            Double amt = categorySums.get(cat);
            if (amt != null && amt > 0.0) {
                categoryTotals.add(new CategoryAmount(cat, amt));
            }
        }
        categoryTotals.sort((a, b) -> Double.compare(b.getAmount(), a.getAmount()));

        return new SpendingStats(
                totalIncoming,
                totalOutgoing,
                categoryTotals,
                transferOutCount,
                transferOutAmount,
                transferInCount,
                transferInAmount,
                depositCount,
                depositAmount,
                withdrawCount,
                withdrawAmount,
                billsTopupCount,
                billsTopupAmount
        );
    }

    @NonNull
    public static OfficerBankStats computeOfficerBankStats(
            @NonNull List<User> customers,
            @NonNull List<Account> accounts,
            @NonNull List<Transaction> transactions
    ) {
        int biometricVerified = 0;
        int flagOnlyVerified = 0;
        int unverified = 0;
        for (User u : customers) {
            if (u.isEkycVerified()) {
                if (u.getFaceVector() != null && !u.getFaceVector().isEmpty()) {
                    biometricVerified++;
                } else {
                    flagOnlyVerified++;
                }
            } else {
                unverified++;
            }
        }

        int checkingCount = 0;
        int savingCount = 0;
        int mortgageCount = 0;
        double checkingBalance = 0.0;
        double savingBalance = 0.0;
        double totalLoanPrincipal = 0.0;
        double savingRateSum = 0.0;

        for (Account acc : accounts) {
            if (!acc.isActive()) continue;
            AccountType t = acc.toAccountType();
            if (t == AccountType.CHECKING) {
                checkingCount++;
                checkingBalance += acc.getBalance();
            } else if (t == AccountType.SAVING) {
                savingCount++;
                savingBalance += acc.getBalance();
                savingRateSum += acc.getInterestRate();
            } else if (t == AccountType.MORTGAGE) {
                mortgageCount++;
                totalLoanPrincipal += acc.getLoanAmount();
            }
        }

        double avgSavingRate = savingCount == 0 ? 0.0 : savingRateSum / savingCount;

        int successCount = 0;
        double totalVolume = 0.0;
        int transferCount = 0;
        double transferVol = 0.0;
        int depositCount = 0;
        double depositVol = 0.0;
        int withdrawCount = 0;
        double withdrawVol = 0.0;
        int utilityCount = 0;
        double utilityVol = 0.0;

        for (Transaction tx : transactions) {
            if (tx.toStatus() != TransactionStatus.SUCCESS) continue;
            successCount++;
            totalVolume += tx.getAmount();
            TransactionType tt = tx.toType();
            if (tt == TransactionType.TRANSFER) {
                transferCount++;
                transferVol += tx.getAmount();
            } else if (tt == TransactionType.DEPOSIT) {
                depositCount++;
                depositVol += tx.getAmount();
            } else if (tt == TransactionType.WITHDRAWAL) {
                withdrawCount++;
                withdrawVol += tx.getAmount();
            } else if (tt == TransactionType.BILL_PAYMENT || tt == TransactionType.PHONE_TOPUP) {
                utilityCount++;
                utilityVol += tx.getAmount();
            }
        }

        List<OfficerTxSummary> summaries = Arrays.asList(
                new OfficerTxSummary("Chuyển khoản", transferCount, transferVol, 0xFF3D5AFEL),
                new OfficerTxSummary("Nạp tiền / Giải ngân", depositCount, depositVol, 0xFF10B981L),
                new OfficerTxSummary("Rút tiền", withdrawCount, withdrawVol, 0xFFEF4444L),
                new OfficerTxSummary("Hóa đơn & ĐT", utilityCount, utilityVol, 0xFFF59E0BL)
        );

        return new OfficerBankStats(
                customers.size(),
                biometricVerified,
                flagOnlyVerified,
                unverified,
                checkingCount,
                savingCount,
                mortgageCount,
                checkingBalance,
                savingBalance,
                totalLoanPrincipal,
                avgSavingRate,
                successCount,
                totalVolume,
                summaries
        );
    }

    public static double calculateMortgageMonthlyPayment(double principal, double annualRate, int months) {
        if (principal <= 0.0 || months <= 0) {
            return 0.0;
        }
        double r = annualRate / 100.0 / 12.0;
        if (r == 0.0) {
            return principal / months;
        }
        double factor = Math.pow(1.0 + r, months);
        return principal * r * factor / (factor - 1.0);
    }

    @Nullable
    public static String validateInterestRate(@Nullable Double rate) {
        if (rate == null) {
            return "Vui lòng nhập lãi suất hợp lệ (VD: 6.5)";
        }
        if (rate <= 0.0 || rate > 30.0) {
            return "Lãi suất phải nằm trong khoảng 0.1% – 30.0%/năm";
        }
        return null;
    }

    @Nullable
    public static String validateCustomerProfile(
            @NonNull String fullName,
            @NonNull String phone,
            @NonNull String nationalId
    ) {
        if (fullName.trim().length() < 2) {
            return "Họ tên phải có ít nhất 2 ký tự";
        }
        String cleanPhone = phone.trim().replace(" ", "");
        if (cleanPhone.length() < 9 || cleanPhone.length() > 11 || !isAllDigits(cleanPhone)) {
            return "Số điện thoại phải gồm 9–11 chữ số";
        }
        String cleanId = nationalId.trim().replace(" ", "");
        if (!cleanId.isEmpty() && (cleanId.length() < 9 || cleanId.length() > 12 || !isAllDigits(cleanId))) {
            return "Số CCCD/CMND phải gồm 9–12 chữ số";
        }
        return null;
    }

    private static boolean isAllDigits(@NonNull String s) {
        for (int i = 0; i < s.length(); i++) {
            if (!Character.isDigit(s.charAt(i))) {
                return false;
            }
        }
        return true;
    }
}
