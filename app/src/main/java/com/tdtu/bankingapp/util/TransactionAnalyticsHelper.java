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
        TRANSFER("Chuyển trả / Chuyển đi", 0xFF3D5AFEL),
        BILLS_TOPUP("Hóa đơn (Điện/Nước/Net)", 0xFFF59E0BL),
        TELECOM_TOPUP("Nạp ĐT & Viễn thông", 0xFF10B981L),
        TRAVEL_SHOPPING("Du lịch & Mua sắm", 0xFF0EA5E9L),
        FINANCE_EDUCATION("Bảo hiểm, Học phí & Trả góp", 0xFF8B5CF6L),
        WITHDRAW_OTHER("Rút tiền & Chi khác", 0xFFEF4444L);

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
        private final int count;

        public CategoryAmount(@NonNull ExpenseCategory category, double amount) {
            this(category, amount, amount > 0.0 ? 1 : 0);
        }

        public CategoryAmount(@NonNull ExpenseCategory category, double amount, int count) {
            this.category = category;
            this.amount = amount;
            this.count = count;
        }

        @NonNull public ExpenseCategory getCategory() { return category; }
        public double getAmount() { return amount; }
        public int getCount() { return count; }
    }

    public static final class SpendingStats {
        private final double totalIncoming;
        private final double totalOutgoing;
        private final List<CategoryAmount> categoryTotals;
        private final List<CategoryAmount> allCategoryTotals;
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
            this(totalIncoming, totalOutgoing, categoryTotals, categoryTotals, 0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0);
        }

        public SpendingStats(
                double totalIncoming,
                double totalOutgoing,
                @NonNull List<CategoryAmount> categoryTotals,
                @NonNull List<CategoryAmount> allCategoryTotals,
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
            this.allCategoryTotals = allCategoryTotals;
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
        @NonNull public List<CategoryAmount> getAllCategoryTotals() { return allCategoryTotals; }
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
            return ExpenseCategory.TELECOM_TOPUP;
        }
        String text = (tx.getToBankName() + " " + tx.getDescription()).toLowerCase(Locale.ROOT);
        if (type == TransactionType.BILL_PAYMENT) {
            if (text.contains("máy bay") || text.contains("cgv") || text.contains("phim")
                    || text.contains("khách sạn") || text.contains("vinpearl")
                    || text.contains("agoda") || text.contains("booking")
                    || text.contains("e-commerce") || text.contains("shopee")
                    || text.contains("lazada") || text.contains("tiki") || text.contains("vnpay")) {
                return ExpenseCategory.TRAVEL_SHOPPING;
            }
            if (text.contains("bảo hiểm") || text.contains("bảo việt") || text.contains("học phí")
                    || text.contains("tdtu") || text.contains("tôn đức thắng")
                    || text.contains("trả góp") || text.contains("trả nợ") || text.contains("vay")) {
                return ExpenseCategory.FINANCE_EDUCATION;
            }
            return ExpenseCategory.BILLS_TOPUP;
        }
        if (type == TransactionType.OTHER
                && (text.contains("trả góp") || text.contains("trả nợ") || text.contains("vay"))) {
            return ExpenseCategory.FINANCE_EDUCATION;
        }
        return ExpenseCategory.WITHDRAW_OTHER;
    }

    @NonNull
    private static List<CategoryAmount> buildEmptyAllCategories() {
        List<CategoryAmount> list = new ArrayList<>();
        for (ExpenseCategory cat : ExpenseCategory.values()) {
            list.add(new CategoryAmount(cat, 0.0, 0));
        }
        return list;
    }

    @NonNull
    public static SpendingStats computeSpendingStats(
            @NonNull List<Transaction> transactions,
            @NonNull Set<String> ownedAccountIds
    ) {
        if (ownedAccountIds.isEmpty()) {
            return new SpendingStats(0.0, 0.0, Collections.emptyList(), buildEmptyAllCategories(),
                    0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0, 0, 0.0);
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
        Map<ExpenseCategory, Integer> categoryCounts = new EnumMap<>(ExpenseCategory.class);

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
                Integer cnt = categoryCounts.get(cat);
                categoryCounts.put(cat, (cnt != null ? cnt : 0) + 1);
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
        List<CategoryAmount> allCategoryTotals = new ArrayList<>();
        for (ExpenseCategory cat : ExpenseCategory.values()) {
            Double amtObj = categorySums.get(cat);
            Integer cntObj = categoryCounts.get(cat);
            double amt = amtObj != null ? amtObj : 0.0;
            int cnt = cntObj != null ? cntObj : 0;
            CategoryAmount item = new CategoryAmount(cat, amt, cnt);
            allCategoryTotals.add(item);
            if (amt > 0.0) {
                categoryTotals.add(item);
            }
        }
        categoryTotals.sort((a, b) -> Double.compare(b.getAmount(), a.getAmount()));

        return new SpendingStats(
                totalIncoming,
                totalOutgoing,
                categoryTotals,
                allCategoryTotals,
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
        int billsCount = 0;
        double billsVol = 0.0;
        int telecomCount = 0;
        double telecomVol = 0.0;
        int lifestyleEduCount = 0;
        double lifestyleEduVol = 0.0;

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
            } else if (tt == TransactionType.PHONE_TOPUP) {
                telecomCount++;
                telecomVol += tx.getAmount();
            } else if (tt == TransactionType.BILL_PAYMENT) {
                ExpenseCategory cat = classifyExpenseCategory(tx);
                if (cat == ExpenseCategory.TRAVEL_SHOPPING || cat == ExpenseCategory.FINANCE_EDUCATION) {
                    lifestyleEduCount++;
                    lifestyleEduVol += tx.getAmount();
                } else {
                    billsCount++;
                    billsVol += tx.getAmount();
                }
            } else {
                lifestyleEduCount++;
                lifestyleEduVol += tx.getAmount();
            }
        }

        List<OfficerTxSummary> summaries = Arrays.asList(
                new OfficerTxSummary("Chuyển trả / Chuyển khoản", transferCount, transferVol, 0xFF3D5AFEL),
                new OfficerTxSummary("Nạp tiền / Giải ngân", depositCount, depositVol, 0xFF10B981L),
                new OfficerTxSummary("Rút tiền", withdrawCount, withdrawVol, 0xFFEF4444L),
                new OfficerTxSummary("Hóa đơn (Điện/Nước/Net)", billsCount, billsVol, 0xFFF59E0BL),
                new OfficerTxSummary("Nạp ĐT & Viễn thông", telecomCount, telecomVol, 0xFF16A34AL),
                new OfficerTxSummary("Du lịch, Mua sắm & Học phí", lifestyleEduCount, lifestyleEduVol, 0xFF8B5CF6L)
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

    public static final double DAILY_TRANSFER_LIMIT_VND = 200_000_000.0;
    public static final double DEMAND_SAVING_EARLY_ANNUAL_RATE = 0.5;
    public static final int SAVING_INTEREST_COOLDOWN_DAYS = 28;

    public static final class SavingInterestBreakdown {
        private final double principal;
        private final double annualRate;
        private final int termMonths;
        private final double monthlyInterest;
        private final double termTotalInterest;
        private final double maturityTotal;

        public SavingInterestBreakdown(
                double principal,
                double annualRate,
                int termMonths,
                double monthlyInterest,
                double termTotalInterest,
                double maturityTotal
        ) {
            this.principal = principal;
            this.annualRate = annualRate;
            this.termMonths = termMonths;
            this.monthlyInterest = monthlyInterest;
            this.termTotalInterest = termTotalInterest;
            this.maturityTotal = maturityTotal;
        }

        public double getPrincipal() { return principal; }
        public double getAnnualRate() { return annualRate; }
        public int getTermMonths() { return termMonths; }
        public double getMonthlyInterest() { return monthlyInterest; }
        public double getTermTotalInterest() { return termTotalInterest; }
        public double getMaturityTotal() { return maturityTotal; }
    }

    public static final class MortgageInstallmentBreakdown {
        private final double remainingPrincipal;
        private final double annualRate;
        private final int remainingMonths;
        private final double principalThisPeriod;
        private final double interestThisPeriod;
        private final double totalThisPeriod;
        private final double biWeeklyAmount;
        private final double payoffTotal;

        public MortgageInstallmentBreakdown(
                double remainingPrincipal,
                double annualRate,
                int remainingMonths,
                double principalThisPeriod,
                double interestThisPeriod,
                double totalThisPeriod,
                double biWeeklyAmount,
                double payoffTotal
        ) {
            this.remainingPrincipal = remainingPrincipal;
            this.annualRate = annualRate;
            this.remainingMonths = remainingMonths;
            this.principalThisPeriod = principalThisPeriod;
            this.interestThisPeriod = interestThisPeriod;
            this.totalThisPeriod = totalThisPeriod;
            this.biWeeklyAmount = biWeeklyAmount;
            this.payoffTotal = payoffTotal;
        }

        public double getRemainingPrincipal() { return remainingPrincipal; }
        public double getAnnualRate() { return annualRate; }
        public int getRemainingMonths() { return remainingMonths; }
        public double getPrincipalThisPeriod() { return principalThisPeriod; }
        public double getInterestThisPeriod() { return interestThisPeriod; }
        public double getTotalThisPeriod() { return totalThisPeriod; }
        public double getBiWeeklyAmount() { return biWeeklyAmount; }
        public double getPayoffTotal() { return payoffTotal; }
    }

    @NonNull
    public static SavingInterestBreakdown calculateSavingInterest(
            double principal,
            double annualRate,
            int termMonths
    ) {
        double safePrincipal = Math.max(0.0, principal);
        double safeRate = Math.max(0.0, annualRate);
        int safeTerm = Math.max(1, termMonths);
        double monthly = safePrincipal * (safeRate / 100.0) / 12.0;
        double totalInterest = monthly * safeTerm;
        double maturity = safePrincipal + totalInterest;
        return new SavingInterestBreakdown(safePrincipal, safeRate, safeTerm, monthly, totalInterest, maturity);
    }

    public static double calculateEarlyWithdrawalInterest(double principal, int daysHeld) {
        if (principal <= 0.0 || daysHeld <= 0) {
            return 0.0;
        }
        return principal * (DEMAND_SAVING_EARLY_ANNUAL_RATE / 100.0) * (daysHeld / 365.0);
    }

    @NonNull
    public static MortgageInstallmentBreakdown calculateMortgageInstallmentBreakdown(@Nullable Account account) {
        if (account == null || account.getLoanAmount() <= 0.0 || account.getRemainingMonths() <= 0) {
            return new MortgageInstallmentBreakdown(0.0, 0.0, 0, 0.0, 0.0, 0.0, 0.0, 0.0);
        }
        double remaining = account.getLoanAmount();
        double annualRate = Math.max(0.0, account.getLoanInterestRate());
        int months = account.getRemainingMonths();
        double monthlyRate = annualRate / 100.0 / 12.0;
        double interestThisPeriod = remaining * monthlyRate;

        double scheduled = account.getMonthlyPayment() > 0.0
                ? account.getMonthlyPayment()
                : calculateMortgageMonthlyPayment(remaining, annualRate, months);
        double totalIfFinal = remaining + interestThisPeriod;
        double totalThisPeriod;
        double principalThisPeriod;

        if (months <= 1 || scheduled >= totalIfFinal) {
            principalThisPeriod = remaining;
            totalThisPeriod = totalIfFinal;
        } else {
            totalThisPeriod = scheduled;
            principalThisPeriod = Math.max(0.0, Math.min(remaining, scheduled - interestThisPeriod));
        }

        double roundedPrincipal = Math.round(principalThisPeriod);
        double roundedInterest = Math.round(interestThisPeriod);
        double roundedTotal = Math.round(totalThisPeriod);
        double payoffTotal = Math.round(remaining + interestThisPeriod);
        return new MortgageInstallmentBreakdown(
                remaining,
                annualRate,
                months,
                roundedPrincipal,
                roundedInterest,
                roundedTotal,
                Math.round(roundedTotal / 2.0),
                payoffTotal
        );
    }

    @Nullable
    public static String validateTransactionAmount(double amount) {
        if (Double.isNaN(amount) || Double.isInfinite(amount) || amount <= 0.0) {
            return "Số tiền giao dịch phải lớn hơn 0 ₫";
        }
        return null;
    }

    @Nullable
    public static String validateAccountTypePermission(@Nullable Account account, @NonNull String operation) {
        if (account == null) {
            return "Không tìm thấy tài khoản";
        }
        if (!account.isActive()) {
            return "Tài khoản không tồn tại hoặc đã bị khóa";
        }
        AccountType type = account.toAccountType();
        if ("TRANSFER".equals(operation) && type != AccountType.CHECKING) {
            return "Chỉ Tài khoản Thanh toán (Checking) mới được phép chuyển khoản.";
        }
        if ("BILL_PAYMENT".equals(operation) && type != AccountType.CHECKING) {
            return "Chỉ Tài khoản Thanh toán (Checking) mới được thanh toán hóa đơn & tiện ích.";
        }
        if ("DEPOSIT".equals(operation) && type == AccountType.MORTGAGE) {
            return "Không thể nạp tiền trực tiếp vào Tài khoản Vay. Vui lòng dùng chức năng Thanh toán kỳ vay.";
        }
        if (("WITHDRAWAL".equals(operation) || "WITHDRAW".equals(operation)) && type == AccountType.MORTGAGE) {
            return "Không thể rút tiền trực tiếp từ Tài khoản Vay thế chấp.";
        }
        return null;
    }

    @Nullable
    public static String validateDailyTransferLimit(double todayOutgoingTransferTotal, double newTransferAmount) {
        String amtErr = validateTransactionAmount(newTransferAmount);
        if (amtErr != null) {
            return amtErr;
        }
        double safeToday = Math.max(0.0, todayOutgoingTransferTotal);
        if (safeToday + newTransferAmount > DAILY_TRANSFER_LIMIT_VND) {
            double remaining = Math.max(0.0, DAILY_TRANSFER_LIMIT_VND - safeToday);
            return "Vượt hạn mức chuyển khoản tối đa 200.000.000 ₫/ngày (còn lại "
                    + BankingFormatters.formatVnd(remaining) + ").";
        }
        return null;
    }

    /**
     * Validates whether a bank officer may soft-close an account at the counter.
     * Closed accounts cannot be closed twice, and mortgage loans with remaining debt/terms cannot be closed.
     */
    @Nullable
    public static String validateAccountClosure(@Nullable Account account) {
        if (account == null) {
            return "Không tìm thấy thông tin tài khoản";
        }
        if (!account.isActive()) {
            return "Tài khoản này đã được đóng trước đó";
        }
        if (account.toAccountType() == AccountType.MORTGAGE
                && (account.getLoanAmount() > 0.0 || account.getRemainingMonths() > 0)) {
            return "Không thể đóng tài khoản vay thế chấp khi còn dư nợ hoặc kỳ hạn trả góp chưa tất toán.";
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

    @Nullable
    public static String validateSavingInterestCredit(@Nullable Account account, long nowMillis) {
        if (account == null) {
            return "Không tìm thấy thông tin tài khoản tiết kiệm";
        }
        if (!account.isActive()) {
            return "Tài khoản đã bị khóa hoặc đã đóng";
        }
        if (account.toAccountType() != AccountType.SAVING) {
            return "Chỉ áp dụng kết toán lãi cho Tài khoản Tiết kiệm";
        }
        if (account.getBalance() <= 0.0 || account.getInterestRate() <= 0.0) {
            return "Số dư và lãi suất phải lớn hơn 0 để tính lãi";
        }
        if (account.getLastInterestCreditedAt() != null) {
            long lastMs = account.getLastInterestCreditedAt().toDate().getTime();
            long minGapMs = SAVING_INTEREST_COOLDOWN_DAYS * 86_400_000L;
            if (nowMillis >= lastMs && (nowMillis - lastMs) < minGapMs) {
                return "Sổ tiết kiệm đã được chi trả lãi kỳ này (gần nhất: "
                        + BankingFormatters.formatOpenedDate(lastMs)
                        + "). Vui lòng chờ đủ " + SAVING_INTEREST_COOLDOWN_DAYS + " ngày cho kỳ tiếp theo.";
            }
        }
        return null;
    }

    @Nullable
    public static String validateDuplicateCustomerIdentity(
            @NonNull List<User> existingCustomers,
            @NonNull User candidate
    ) {
        String cleanId = candidate.getNationalId().trim().replace(" ", "");
        String cleanPhone = candidate.getPhoneNumber().trim().replace(" ", "");
        for (User other : existingCustomers) {
            if (other == null || other.getUid().equals(candidate.getUid())) {
                continue;
            }
            if (!cleanId.isEmpty() && cleanId.equals(other.getNationalId().trim().replace(" ", ""))) {
                return "Số CCCD/CMND đã tồn tại trên hồ sơ khách hàng " + other.getFullName();
            }
            if (!cleanPhone.isEmpty() && cleanPhone.equals(other.getPhoneNumber().trim().replace(" ", ""))) {
                return "Số điện thoại đã thuộc về khách hàng " + other.getFullName();
            }
        }
        return null;
    }

    @Nullable
    public static String validateAccountOpeningRequest(
            @NonNull User owner,
            @NonNull AccountType type,
            double initialOrDisbursementAmount,
            double loanAmount,
            @Nullable Double rate,
            @Nullable String disbursementCheckingId
    ) {
        if (!owner.isActive()) {
            return "Khách hàng đang bị khóa — cần mở khóa trước khi mở tài khoản mới";
        }
        if (owner.getNationalId().trim().isEmpty()) {
            return "Khách hàng chưa cập nhật số CCCD/CMND trong hồ sơ. Vui lòng cập nhật CCCD trước khi mở tài khoản.";
        }
        switch (type) {
            case CHECKING:
                if (initialOrDisbursementAmount < 0.0) {
                    return "Số dư ban đầu không hợp lệ";
                }
                return null;
            case SAVING:
                if (initialOrDisbursementAmount < 100_000.0) {
                    return "TK Tiết kiệm cần gửi tối thiểu 100.000 ₫";
                }
                return validateInterestRate(rate);
            case MORTGAGE:
                if (loanAmount < 1_000_000.0) {
                    return "Số tiền vay tối thiểu 1.000.000 ₫";
                }
                String rateErr = validateInterestRate(rate);
                if (rateErr != null) {
                    return rateErr;
                }
                if (initialOrDisbursementAmount < 0.0) {
                    return "Số tiền giải ngân không hợp lệ";
                }
                if (initialOrDisbursementAmount > loanAmount) {
                    return "Số tiền giải ngân không được vượt quá dư nợ vay gốc";
                }
                if (initialOrDisbursementAmount > 0.0
                        && (disbursementCheckingId == null || disbursementCheckingId.trim().isEmpty())) {
                    return "Vui lòng chọn Tài khoản Thanh toán (Checking) để nhận tiền giải ngân, hoặc đặt số tiền giải ngân = 0 ₫";
                }
                return null;
            default:
                return null;
        }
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
