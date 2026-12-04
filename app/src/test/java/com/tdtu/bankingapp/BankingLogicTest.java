package com.tdtu.bankingapp;

import static org.junit.Assert.*;

import com.tdtu.bankingapp.data.model.Account;
import com.tdtu.bankingapp.data.model.AccountType;
import com.tdtu.bankingapp.data.model.Transaction;
import com.tdtu.bankingapp.data.model.TransactionStatus;
import com.tdtu.bankingapp.data.model.TransactionType;
import com.tdtu.bankingapp.data.model.User;
import com.tdtu.bankingapp.util.BankingFormatters;
import com.tdtu.bankingapp.util.BankingNotificationHelper;
import com.tdtu.bankingapp.util.FaceVectorHelper;
import com.tdtu.bankingapp.util.MockInterbankHelper;
import com.tdtu.bankingapp.util.OtpDeliveryService;
import com.tdtu.bankingapp.util.PasswordStrengthHelper;
import com.tdtu.bankingapp.util.PendingAction;
import com.tdtu.bankingapp.util.PendingTransactionHolder;
import com.tdtu.bankingapp.util.SecurityCryptoHelper;
import com.tdtu.bankingapp.util.SessionTimeoutHelper;
import com.tdtu.bankingapp.util.SessionTimeoutHelper.TimeoutAction;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.ExpenseCategory;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.MortgageInstallmentBreakdown;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.OfficerBankStats;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.SavingInterestBreakdown;
import com.tdtu.bankingapp.util.TransactionAnalyticsHelper.SpendingStats;
import com.google.firebase.Timestamp;
import org.junit.Test;
import java.time.Instant;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class BankingLogicTest {

    @Test
    public void savingAccountCalculatesMonthlyProfitAccurately() {
        Account saving = new Account();
        saving.setAccountId("acc-1");
        saving.setType(AccountType.SAVING.name());
        saving.setBalance(120_000_000.0);
        saving.setInterestRate(6.0);
        assertEquals(600_000.0, saving.monthlyProfit(), 0.01);

        Account checking = new Account();
        checking.setAccountId("acc-2");
        checking.setType(AccountType.CHECKING.name());
        checking.setBalance(120_000_000.0);
        checking.setInterestRate(6.0);
        assertEquals(0.0, checking.monthlyProfit(), 0.01);
    }

    @Test
    public void maskAccountNumberHidesAllButLast4Digits() {
        assertEquals("**** **** 6789", BankingFormatters.maskAccountNumber("0968123456789"));
        assertEquals("1234", BankingFormatters.maskAccountNumber("1234"));
    }

    @Test
    public void amountToVietnameseWordsFormatsNumbersAccurately() {
        assertEquals("Không đồng", BankingFormatters.amountToVietnameseWords(0.0));
        assertEquals("Một trăm linh năm nghìn đồng", BankingFormatters.amountToVietnameseWords(105_000.0));
        assertEquals(
                "Năm triệu không trăm hai mươi mốt nghìn đồng",
                BankingFormatters.amountToVietnameseWords(5_021_000.0)
        );
        assertEquals("Mười lăm triệu đồng", BankingFormatters.amountToVietnameseWords(15_000_000.0));
        assertEquals("Một tỷ hai trăm triệu đồng", BankingFormatters.amountToVietnameseWords(1_200_000_000.0));
    }

    @Test
    public void generateOtpProduces6DigitNumericString() {
        for (int i = 0; i < 50; i++) {
            String otp = BankingFormatters.generateOtp();
            assertEquals(6, otp.length());
            for (int c = 0; c < otp.length(); c++) {
                assertTrue(Character.isDigit(otp.charAt(c)));
            }
            int num = Integer.parseInt(otp);
            assertTrue(num >= 100000 && num <= 999999);
        }
    }

    @Test
    public void smartOtpTransactionPinHashingVerifiesValidPinAndRejectsWrongPin() {
        String uid = "user-123";
        String hash = SecurityCryptoHelper.hashTransactionPin(uid, "258046");
        assertTrue(SecurityCryptoHelper.verifyTransactionPin(uid, "258046", hash));
        assertFalse(SecurityCryptoHelper.verifyTransactionPin(uid, "000000", hash));
        assertFalse(SecurityCryptoHelper.verifyTransactionPin("other-uid", "258046", hash));
    }

    @Test
    public void faceVectorCosineSimilarityDetectsSameVsDifferentAndRejectsEmpty() {
        List<Double> enrolledGeo = Arrays.asList(0.01, 0.42, 0.00, 0.78, 0.72, 0.36, 0.80, 0.81, 2.05, 1.24, 0.92, 1.32);
        List<Double> enrolled = new ArrayList<>(enrolledGeo);
        List<Double> samePerson = new ArrayList<>(Arrays.asList(0.02, 0.43, -0.01, 0.79, 0.73, 0.35, 0.81, 0.79, 2.08, 1.26, 0.93, 1.30));
        // Lookalike: identical 12-D geometry, completely different 512-D ArcFace neural embedding
        List<Double> lookalikeDiffPerson = new ArrayList<>(enrolledGeo);
        List<Double> legacy204Profile = new ArrayList<>(enrolledGeo);

        for (int i = 0; i < 512; i++) {
            double base = Math.sin(i * 0.37 + 0.5);
            double jitter = base + 0.04 * Math.cos(i * 1.1);
            double imposter = Math.cos(i * 1.73 - 0.9);
            enrolled.add(base);
            samePerson.add(jitter);
            lookalikeDiffPerson.add(imposter);
            if (i < 192) {
                legacy204Profile.add(base);
            }
        }

        assertTrue(FaceVectorHelper.hasDeepProfile(enrolled));
        assertFalse(FaceVectorHelper.hasDeepProfile(legacy204Profile));
        assertFalse(FaceVectorHelper.hasDeepProfile(enrolledGeo));
        assertTrue(FaceVectorHelper.isFaceMatch(enrolled, samePerson));
        assertTrue(FaceVectorHelper.computeMatchScorePercent(enrolled, samePerson) >= 85);
        assertFalse(FaceVectorHelper.isFaceMatch(enrolled, lookalikeDiffPerson));
        assertTrue(FaceVectorHelper.computeMatchScorePercent(enrolled, lookalikeDiffPerson) < 45);
        assertFalse(FaceVectorHelper.isFaceMatch(legacy204Profile, legacy204Profile));
        assertFalse(FaceVectorHelper.isFaceMatch(enrolledGeo, enrolledGeo));
        assertFalse(FaceVectorHelper.isFaceMatch(Collections.emptyList(), samePerson));
        assertFalse(FaceVectorHelper.isFaceMatch(enrolled, Collections.emptyList()));
    }

    @Test
    public void pendingTransactionHolderStoresAndClearsPendingActionsSafely() {
        PendingTransactionHolder holder = new PendingTransactionHolder();
        assertNull(holder.get());

        Transaction tx = new Transaction();
        tx.setFromAccountId("acc1");
        tx.setToAccountNumber("0968999999999");
        tx.setAmount(5_500_000.0);
        tx.setType(TransactionType.TRANSFER.name());

        holder.set(new PendingAction.Transfer(tx));
        PendingAction stored = holder.get();
        assertTrue(stored instanceof PendingAction.Transfer);
        assertEquals(5_500_000.0, ((PendingAction.Transfer) stored).getTransaction().getAmount(), 0.01);

        holder.clear();
        assertNull(holder.get());
    }

    @Test
    public void deepLinkParsingExtractsRouteCleanly() {
        String raw = "Nhấn nút bên dưới để chuyển khoản ngay. [deep_link:banking://transfer]";
        Pattern pattern = Pattern.compile("\\[deep_link:(banking://[^\\]]+)\\]");
        Matcher matcher = pattern.matcher(raw);
        assertTrue(matcher.find());
        String link = matcher.group(1);
        String clean = raw.replaceAll("\\[deep_link:(banking://[^\\]]+)\\]", "").trim();

        assertEquals("banking://transfer", link);
        assertEquals("Nhấn nút bên dưới để chuyển khoản ngay.", clean);
    }

    @Test
    public void mortgageBiweeklyPaymentIsHalfOfMonthlyPayment() {
        Account mortgage = new Account();
        mortgage.setType(AccountType.MORTGAGE.name());
        mortgage.setLoanAmount(500_000_000.0);
        mortgage.setMonthlyPayment(6_000_000.0);
        mortgage.setRemainingMonths(120);
        assertEquals(3_000_000.0, mortgage.getMonthlyPayment() / 2.0, 0.01);
    }

    @Test
    public void expenseClassificationGroupsTransactionsIntoAccurateSpendingCategories() {
        Transaction transfer = new Transaction();
        transfer.setType(TransactionType.TRANSFER.name());

        Transaction electric = new Transaction();
        electric.setType(TransactionType.BILL_PAYMENT.name());
        electric.setToBankName("EVN TP.HCM");

        Transaction movie = new Transaction();
        movie.setType(TransactionType.BILL_PAYMENT.name());
        movie.setToBankName("CGV Cinemas");

        Transaction withdraw = new Transaction();
        withdraw.setType(TransactionType.WITHDRAWAL.name());

        Transaction topup = new Transaction();
        topup.setType(TransactionType.PHONE_TOPUP.name());

        Transaction tuition = new Transaction();
        tuition.setType(TransactionType.BILL_PAYMENT.name());
        tuition.setToBankName("ĐH Tôn Đức Thắng");
        tuition.setDescription("Đóng học phí TDTU");

        assertEquals(ExpenseCategory.TRANSFER, TransactionAnalyticsHelper.classifyExpenseCategory(transfer));
        assertEquals(ExpenseCategory.BILLS_TOPUP, TransactionAnalyticsHelper.classifyExpenseCategory(electric));
        assertEquals(ExpenseCategory.TRAVEL_SHOPPING, TransactionAnalyticsHelper.classifyExpenseCategory(movie));
        assertEquals(ExpenseCategory.WITHDRAW_OTHER, TransactionAnalyticsHelper.classifyExpenseCategory(withdraw));
        assertEquals(ExpenseCategory.TELECOM_TOPUP, TransactionAnalyticsHelper.classifyExpenseCategory(topup));
        assertEquals(ExpenseCategory.FINANCE_EDUCATION, TransactionAnalyticsHelper.classifyExpenseCategory(tuition));
    }

    @Test
    public void computeSpendingStatsAggregatesInflowsOutflowsAndCategoriesAcrossUserAccounts() {
        Set<String> owned = new HashSet<>(Arrays.asList("acc-1", "acc-2"));

        Transaction t1 = new Transaction();
        t1.setTxId("1");
        t1.setToAccountId("acc-1");
        t1.setAmount(5_000_000.0);
        t1.setType(TransactionType.DEPOSIT.name());
        t1.setStatus(TransactionStatus.SUCCESS.name());

        Transaction t2 = new Transaction();
        t2.setTxId("2");
        t2.setFromAccountId("acc-1");
        t2.setToAccountId("ext");
        t2.setAmount(1_200_000.0);
        t2.setType(TransactionType.TRANSFER.name());
        t2.setStatus(TransactionStatus.SUCCESS.name());

        Transaction t3 = new Transaction();
        t3.setTxId("3");
        t3.setFromAccountId("acc-2");
        t3.setToAccountNumber("EVN");
        t3.setToBankName("EVN TP.HCM");
        t3.setAmount(300_000.0);
        t3.setType(TransactionType.BILL_PAYMENT.name());
        t3.setStatus(TransactionStatus.SUCCESS.name());

        Transaction t4 = new Transaction();
        t4.setTxId("");
        t4.setFromAccountId("ext-sender");
        t4.setToAccountId("acc-2");
        t4.setAmount(800_000.0);
        t4.setType("transfer");
        t4.setStatus(TransactionStatus.SUCCESS.name());

        Transaction tFailed = new Transaction();
        tFailed.setTxId("5");
        tFailed.setFromAccountId("acc-1");
        tFailed.setToAccountId("ext");
        tFailed.setAmount(9_999_000.0);
        tFailed.setType(TransactionType.TRANSFER.name());
        tFailed.setStatus(TransactionStatus.FAILED.name());

        Transaction t2Dup = new Transaction(t2);

        SpendingStats stats = TransactionAnalyticsHelper.computeSpendingStats(
                Arrays.asList(t1, t2, t3, t4, tFailed, t2Dup), owned
        );
        assertEquals(5_800_000.0, stats.getTotalIncoming(), 0.01);
        assertEquals(1_500_000.0, stats.getTotalOutgoing(), 0.01);
        assertEquals(2, stats.getCategoryTotals().size());
        assertEquals(6, stats.getAllCategoryTotals().size());
        assertEquals(ExpenseCategory.TRANSFER, stats.getCategoryTotals().get(0).getCategory());
        assertEquals(1_200_000.0, stats.getCategoryTotals().get(0).getAmount(), 0.01);
        assertEquals(1, stats.getCategoryTotals().get(0).getCount());
        assertEquals(ExpenseCategory.BILLS_TOPUP, stats.getCategoryTotals().get(1).getCategory());
        assertEquals(300_000.0, stats.getCategoryTotals().get(1).getAmount(), 0.01);

        assertEquals(1, stats.getTransferOutCount());
        assertEquals(1_200_000.0, stats.getTransferOutAmount(), 0.01);
        assertEquals(1, stats.getTransferInCount());
        assertEquals(800_000.0, stats.getTransferInAmount(), 0.01);
        assertEquals(2, stats.getTransferTotalCount());
        assertEquals(2_000_000.0, stats.getTransferTotalAmount(), 0.01);
        assertEquals(1, stats.getDepositCount());
        assertEquals(5_000_000.0, stats.getDepositAmount(), 0.01);
        assertEquals(1, stats.getBillsTopupCount());
        assertEquals(300_000.0, stats.getBillsTopupAmount(), 0.01);
    }

    @Test
    public void officerBusinessValidatorsEnforceRealisticBankingConstraints() {
        assertNull(TransactionAnalyticsHelper.validateInterestRate(6.5));
        assertNotNull(TransactionAnalyticsHelper.validateInterestRate(0.0));
        assertNotNull(TransactionAnalyticsHelper.validateInterestRate(-2.0));
        assertNotNull(TransactionAnalyticsHelper.validateInterestRate(45.0));
        assertNotNull(TransactionAnalyticsHelper.validateInterestRate(null));

        assertNull(TransactionAnalyticsHelper.validateCustomerProfile("Nguyen Van A", "0901234567", "079200012345"));
        assertNotNull(TransactionAnalyticsHelper.validateCustomerProfile("A", "0901234567", ""));
        assertNotNull(TransactionAnalyticsHelper.validateCustomerProfile("Nguyen Van A", "123", ""));
        assertNotNull(TransactionAnalyticsHelper.validateCustomerProfile("Nguyen Van A", "0901234567", "12345"));

        double monthly = TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(120_000_000.0, 12.0, 12);
        assertEquals(10_661_854.68, monthly, 5.0);
    }

    @Test
    public void computeOfficerBankStatsAggregatesEkycAccountsAndTxVolumeAccurately() {
        User u1 = new User();
        u1.setUid("u1");
        u1.setEkycVerified(true);
        u1.setFaceVector(Arrays.asList(0.5, 0.7));

        User u2 = new User();
        u2.setUid("u2");
        u2.setEkycVerified(true);

        User u3 = new User();
        u3.setUid("u3");
        u3.setEkycVerified(false);

        Account a1 = new Account();
        a1.setAccountId("a1");
        a1.setType(AccountType.CHECKING.name());
        a1.setBalance(10_000_000.0);

        Account a2 = new Account();
        a2.setAccountId("a2");
        a2.setType(AccountType.SAVING.name());
        a2.setBalance(50_000_000.0);
        a2.setInterestRate(6.0);

        Account a3 = new Account();
        a3.setAccountId("a3");
        a3.setType(AccountType.MORTGAGE.name());
        a3.setLoanAmount(300_000_000.0);
        a3.setLoanInterestRate(8.5);

        Account a4 = new Account();
        a4.setAccountId("a4");
        a4.setType(AccountType.CHECKING.name());
        a4.setBalance(99_000_000.0);
        a4.setActive(false);

        Transaction t1 = new Transaction();
        t1.setTxId("t1");
        t1.setAmount(2_000_000.0);
        t1.setType(TransactionType.TRANSFER.name());
        t1.setStatus(TransactionStatus.SUCCESS.name());

        Transaction t2 = new Transaction();
        t2.setTxId("t2");
        t2.setAmount(5_000_000.0);
        t2.setType(TransactionType.DEPOSIT.name());
        t2.setStatus(TransactionStatus.SUCCESS.name());

        Transaction t3 = new Transaction();
        t3.setTxId("t3");
        t3.setAmount(999_000.0);
        t3.setType(TransactionType.TRANSFER.name());
        t3.setStatus(TransactionStatus.FAILED.name());

        OfficerBankStats bankStats = TransactionAnalyticsHelper.computeOfficerBankStats(
                Arrays.asList(u1, u2, u3),
                Arrays.asList(a1, a2, a3, a4),
                Arrays.asList(t1, t2, t3)
        );
        assertEquals(3, bankStats.getTotalCustomers());
        assertEquals(1, bankStats.getBiometricVerifiedCount());
        assertEquals(1, bankStats.getFlagOnlyEkycCount());
        assertEquals(1, bankStats.getUnverifiedEkycCount());
        assertEquals(3, bankStats.getTotalAccounts());
        assertEquals(60_000_000.0, bankStats.getTotalDepositsBalance(), 0.01);
        assertEquals(300_000_000.0, bankStats.getTotalLoanPrincipal(), 0.01);
        assertEquals(6.0, bankStats.getAverageSavingRate(), 0.01);
        assertEquals(2, bankStats.getSuccessfulTxCount());
        assertEquals(7_000_000.0, bankStats.getTotalTxVolume(), 0.01);
        assertEquals(6, bankStats.getTxSummaries().size());
    }

    @Test
    public void strongPasswordHelperEnforcesAll5ComplexityCriteria() {
        assertFalse(PasswordStrengthHelper.evaluate("123456").isValidStrong());
        assertFalse(PasswordStrengthHelper.evaluate("abcdefgh").isValidStrong());
        assertFalse(PasswordStrengthHelper.evaluate("Abcdefgh").isValidStrong());
        assertFalse(PasswordStrengthHelper.evaluate("Abcdefg1").isValidStrong());
        assertTrue(PasswordStrengthHelper.evaluate("TdtuBank@2026").isValidStrong());
        assertEquals(5, PasswordStrengthHelper.evaluate("TdtuBank@2026").getScore());
        assertNull(PasswordStrengthHelper.validateStrongPassword("TdtuBank@2026", "TdtuBank@2026"));
        assertNotNull(PasswordStrengthHelper.validateStrongPassword("TdtuBank@2026", "Mismatch@2026"));
    }

    @Test
    public void notificationHelperTracksOperationAlertsAndUnreadCount() {
        BankingNotificationHelper.clearHistory();
        assertEquals(0, BankingNotificationHelper.getUnreadCount());

        Transaction tx = new Transaction();
        tx.setAmount(1_500_000.0);
        tx.setReceiverName("Nguyen Van B");
        tx.setToAccountNumber("0968111222333");
        tx.setToBankName("TDTU Bank");
        tx.setType(TransactionType.TRANSFER.name());

        String summary = BankingNotificationHelper.buildTransferMessage(tx);
        assertTrue(summary.contains("1,500,000"));
        assertTrue(summary.contains("Một triệu năm trăm nghìn đồng"));
        assertTrue(summary.contains("Nguyen Van B"));

        Transaction incomingTx = new Transaction();
        incomingTx.setAmount(2_000_000.0);
        incomingTx.setSenderName("Tran Van A");
        incomingTx.setFromAccountNumber("0968000111222");
        incomingTx.setToAccountNumber("0968999888777");
        incomingTx.setDescription("Tra tien ca phe");
        incomingTx.setType(TransactionType.TRANSFER.name());

        String incomingMsg = BankingNotificationHelper.buildIncomingMoneyMessage(incomingTx);
        assertTrue(incomingMsg.contains("+2,000,000"));
        assertTrue(incomingMsg.contains("Hai triệu đồng"));
        assertTrue(incomingMsg.contains("Tran Van A"));

        BankingNotificationHelper.recordInAppNotification("Chuyển khoản thành công", summary);
        BankingNotificationHelper.recordInAppNotification("Đổi mật khẩu thành công", "Mật khẩu mạnh");
        assertEquals(2, BankingNotificationHelper.getHistory().size());
        assertEquals(2, BankingNotificationHelper.getUnreadCount());
        assertEquals("Đổi mật khẩu thành công", BankingNotificationHelper.getHistory().get(0).getTitle());

        BankingNotificationHelper.markAllRead();
        assertEquals(0, BankingNotificationHelper.getUnreadCount());
        BankingNotificationHelper.clearHistory();
    }

    @Test
    public void computeSpendingStatsPerAccountSeparatesOwnAccountStatsAccurately() {
        Transaction internalTransfer = new Transaction();
        internalTransfer.setTxId("tx-int-1");
        internalTransfer.setFromAccountId("checking-1");
        internalTransfer.setToAccountId("saving-1");
        internalTransfer.setAmount(1_000_000.0);
        internalTransfer.setType(TransactionType.TRANSFER.name());
        internalTransfer.setStatus(TransactionStatus.SUCCESS.name());

        Transaction savingDeposit = new Transaction();
        savingDeposit.setTxId("tx-dep-2");
        savingDeposit.setToAccountId("saving-1");
        savingDeposit.setAmount(500_000.0);
        savingDeposit.setType(TransactionType.DEPOSIT.name());
        savingDeposit.setStatus(TransactionStatus.SUCCESS.name());

        List<Transaction> checkingHistory = Arrays.asList(internalTransfer);
        List<Transaction> savingHistory = Arrays.asList(internalTransfer, savingDeposit);

        TransactionAnalyticsHelper.SpendingStats checkingStats = TransactionAnalyticsHelper.computeSpendingStats(
                checkingHistory,
                new HashSet<>(Arrays.asList("checking-1"))
        );
        TransactionAnalyticsHelper.SpendingStats savingStats = TransactionAnalyticsHelper.computeSpendingStats(
                savingHistory,
                new HashSet<>(Arrays.asList("saving-1"))
        );

        assertEquals(0.0, checkingStats.getTotalIncoming(), 0.01);
        assertEquals(1_000_000.0, checkingStats.getTotalOutgoing(), 0.01);
        assertEquals(1, checkingStats.getTransferOutCount());
        assertEquals(0, checkingStats.getTransferInCount());

        assertEquals(1_500_000.0, savingStats.getTotalIncoming(), 0.01);
        assertEquals(0.0, savingStats.getTotalOutgoing(), 0.01);
        assertEquals(1, savingStats.getTransferInCount());
        assertEquals(1, savingStats.getDepositCount());
    }

    @Test
    public void accountOpenedDateAndActiveDaysCalculateAccurately() {
        ZoneId utc = ZoneId.of("UTC");
        long opened = Instant.parse("2026-11-17T08:30:00Z").toEpochMilli();
        long sameDayLater = Instant.parse("2026-11-17T22:15:00Z").toEpochMilli();
        long after15Days = Instant.parse("2026-12-02T01:00:00Z").toEpochMilli();

        assertEquals("17/11/2026", BankingFormatters.formatOpenedDate(opened, utc));
        assertEquals("--", BankingFormatters.formatOpenedDate(0L, utc));
        assertEquals(0L, BankingFormatters.calculateActiveDays(opened, sameDayLater, utc));
        assertEquals(15L, BankingFormatters.calculateActiveDays(opened, after15Days, utc));
        assertEquals("Hôm nay (0 ngày)", BankingFormatters.formatActiveDaysLabel(0L));
        assertEquals("15 ngày", BankingFormatters.formatActiveDaysLabel(15L));

        Account savingFallback = new Account();
        savingFallback.setCreatedAt(new Timestamp(new Date(opened)));
        assertEquals(opened, savingFallback.resolveOpenedAtMillis());
    }

    @Test
    public void faceVerificationAllowsNaturalPoseAndExpressionVariationsWhileRejectingImposters() {
        List<Double> enrolledGeo = Arrays.asList(0.02, 0.42, -0.01, 0.78, 0.72, 0.36, 0.80, 0.82, 2.05, 1.24, 0.92, 1.32);
        List<Double> smileGeo = Arrays.asList(0.07, 0.48, 0.04, 0.72, 0.84, 0.32, 0.89, 0.91, 2.43, 1.38, 1.29, 1.62);

        List<Double> mirrored = FaceVectorHelper.mirrorGeometricVector(enrolledGeo);
        assertEquals(-0.02, mirrored.get(0), 0.0001);
        assertEquals(0.01, mirrored.get(2), 0.0001);
        assertEquals(0.82, mirrored.get(6), 0.0001);
        assertEquals(0.80, mirrored.get(7), 0.0001);

        double[] u = new double[512];
        double[] orth = new double[512];
        double normU = 0.0;
        for (int i = 0; i < 512; i++) {
            u[i] = Math.sin(i * 0.37 + 0.5);
            normU += u[i] * u[i];
            orth[i] = Math.cos(i * 1.73 - 0.9);
        }
        normU = Math.sqrt(normU);
        double dotUO = 0.0;
        for (int i = 0; i < 512; i++) {
            u[i] /= normU;
            dotUO += u[i] * orth[i];
        }
        double normO = 0.0;
        for (int i = 0; i < 512; i++) {
            orth[i] -= dotUO * u[i];
            normO += orth[i] * orth[i];
        }
        normO = Math.sqrt(normO);
        for (int i = 0; i < 512; i++) {
            orth[i] /= normO;
        }

        List<Double> enrolled = new ArrayList<>(enrolledGeo);
        List<Double> naturalSamePerson = new ArrayList<>(smileGeo);
        List<Double> stranger = new ArrayList<>(enrolledGeo);

        double cosSame = 0.68;
        double sinSame = Math.sqrt(1.0 - cosSame * cosSame);
        double cosStranger = 0.42;
        double sinStranger = Math.sqrt(1.0 - cosStranger * cosStranger);

        for (int i = 0; i < 512; i++) {
            enrolled.add(u[i]);
            naturalSamePerson.add(cosSame * u[i] + sinSame * orth[i]);
            stranger.add(cosStranger * u[i] + sinStranger * orth[i]);
        }

        assertTrue(FaceVectorHelper.isFaceMatch(enrolled, naturalSamePerson));
        assertTrue(FaceVectorHelper.computeMatchScorePercent(enrolled, naturalSamePerson) >= 85);
        assertFalse(FaceVectorHelper.isFaceMatch(enrolled, stranger));
        assertTrue(FaceVectorHelper.computeMatchScorePercent(enrolled, stranger) < 55);
    }

    @Test
    public void notificationHelperPersistsHistoryPerUserAcrossLogoutAndIsolatesUsers() {
        final java.util.Map<String, String> fakePrefs = new java.util.HashMap<>();
        BankingNotificationHelper.HistoryStore fakeStore = new BankingNotificationHelper.HistoryStore() {
            @Override
            public String load(String uid) {
                return fakePrefs.get(uid);
            }

            @Override
            public void save(String uid, String serialized) {
                fakePrefs.put(uid, serialized);
            }

            @Override
            public void remove(String uid) {
                fakePrefs.remove(uid);
            }
        };

        BankingNotificationHelper.setHistoryStoreForTest(fakeStore);
        try {
            // User A logs in and receives notifications
            BankingNotificationHelper.bindUserSession(null, "uid-user-a");
            BankingNotificationHelper.recordInAppNotification("Chuyển khoản thành công", "Chuyển 1,000,000 ₫");
            BankingNotificationHelper.recordInAppNotification("Nhận tiền chuyển khoản", "Nhận +2,000,000 ₫");
            assertEquals(2, BankingNotificationHelper.getHistory().size());
            assertEquals(2, BankingNotificationHelper.getUnreadCount());

            // User A logs out -> RAM cleared, persisted store remains intact
            BankingNotificationHelper.onUserLogout();
            assertEquals(0, BankingNotificationHelper.getHistory().size());

            // User B logs in -> does not see User A notifications
            BankingNotificationHelper.bindUserSession(null, "uid-user-b");
            assertEquals(0, BankingNotificationHelper.getHistory().size());
            BankingNotificationHelper.recordInAppNotification("Nạp ĐT", "Nạp +100,000 ₫");
            BankingNotificationHelper.onUserLogout();

            // User A logs back in -> old notifications restored cleanly
            BankingNotificationHelper.bindUserSession(null, "uid-user-a");
            assertEquals(2, BankingNotificationHelper.getHistory().size());
            assertEquals("Nhận tiền chuyển khoản", BankingNotificationHelper.getHistory().get(0).getTitle());
            assertEquals("Chuyển khoản thành công", BankingNotificationHelper.getHistory().get(1).getTitle());

            // Explicit clearHistory deletes only User A notifications
            BankingNotificationHelper.clearHistory();
            assertEquals(0, BankingNotificationHelper.getHistory().size());
            BankingNotificationHelper.bindUserSession(null, "uid-user-b");
            assertEquals(1, BankingNotificationHelper.getHistory().size());
        } finally {
            BankingNotificationHelper.setHistoryStoreForTest(null);
        }
    }

    @Test
    public void otpRateLimiterAllowsSingleSendAndBlocksSpamBurstsInsideCooldown() {
        OtpDeliveryService.clearSendSlotsForTest();
        try {
            long t0 = 1_700_000_000_000L;
            String session1 = "otp-session-1";
            String session2 = "otp-session-2";

            // First click acquires slot; rapid burst / repeat clicks inside 60s are blocked
            assertTrue(OtpDeliveryService.tryAcquireSendSlot(session1, t0, OtpDeliveryService.OTP_COOLDOWN_MS));
            assertFalse(OtpDeliveryService.tryAcquireSendSlot(session1, t0 + 50, OtpDeliveryService.OTP_COOLDOWN_MS));
            assertFalse(OtpDeliveryService.tryAcquireSendSlot(session1, t0 + 15_000, OtpDeliveryService.OTP_COOLDOWN_MS));
            assertEquals(45L, OtpDeliveryService.getRemainingCooldownSeconds(session1, t0 + 15_000, OtpDeliveryService.OTP_COOLDOWN_MS));

            // Independent session/transaction is unaffected
            assertTrue(OtpDeliveryService.tryAcquireSendSlot(session2, t0 + 100, OtpDeliveryService.OTP_COOLDOWN_MS));

            // Releasing slot (e.g. failed email delivery) allows retry; expiry after 60s allows resend
            OtpDeliveryService.releaseSendSlot(session2);
            assertTrue(OtpDeliveryService.tryAcquireSendSlot(session2, t0 + 200, OtpDeliveryService.OTP_COOLDOWN_MS));
            assertTrue(OtpDeliveryService.tryAcquireSendSlot(session1, t0 + 60_000, OtpDeliveryService.OTP_COOLDOWN_MS));
        } finally {
            OtpDeliveryService.clearSendSlotsForTest();
        }
    }

    @Test
    public void validateAccountClosureBlocksMortgageWithDebtAndAllowsCheckingSaving() {
        assertNotNull(TransactionAnalyticsHelper.validateAccountClosure(null));

        Account checking = new Account();
        checking.setType(AccountType.CHECKING.name());
        checking.setBalance(2_500_000.0);
        assertNull(TransactionAnalyticsHelper.validateAccountClosure(checking));

        Account saving = new Account();
        saving.setType(AccountType.SAVING.name());
        saving.setBalance(0.0);
        assertNull(TransactionAnalyticsHelper.validateAccountClosure(saving));

        Account alreadyClosed = new Account();
        alreadyClosed.setType(AccountType.CHECKING.name());
        alreadyClosed.setActive(false);
        assertNotNull(TransactionAnalyticsHelper.validateAccountClosure(alreadyClosed));

        Account activeMortgage = new Account();
        activeMortgage.setType(AccountType.MORTGAGE.name());
        activeMortgage.setLoanAmount(250_000_000.0);
        activeMortgage.setRemainingMonths(36);
        assertNotNull(TransactionAnalyticsHelper.validateAccountClosure(activeMortgage));

        Account settledMortgage = new Account();
        settledMortgage.setType(AccountType.MORTGAGE.name());
        settledMortgage.setLoanAmount(0.0);
        settledMortgage.setRemainingMonths(0);
        assertNull(TransactionAnalyticsHelper.validateAccountClosure(settledMortgage));
    }

    @Test
    public void sessionTimeoutEnforcesBackgroundLockAt2MinutesAndSignOutAt10Minutes() {
        assertFalse(SessionTimeoutHelper.isAuthenticatedRoute(null));
        assertFalse(SessionTimeoutHelper.isAuthenticatedRoute("session_check?locked=true"));
        assertFalse(SessionTimeoutHelper.isAuthenticatedRoute("login"));
        assertFalse(SessionTimeoutHelper.isAuthenticatedRoute("register"));
        assertTrue(SessionTimeoutHelper.isAuthenticatedRoute("home"));
        assertTrue(SessionTimeoutHelper.isAuthenticatedRoute("officer"));
        assertTrue(SessionTimeoutHelper.isAuthenticatedRoute("otp/5000000/abc"));

        // Foreground idle progression: normal -> 30s warning -> 10m sign out
        assertEquals(TimeoutAction.NONE,
                SessionTimeoutHelper.evaluateForegroundTimeout(5 * 60_000L, true));
        assertEquals(TimeoutAction.SHOW_WARNING,
                SessionTimeoutHelper.evaluateForegroundTimeout(9 * 60_000L + 35_000L, true));
        assertEquals(25L,
                SessionTimeoutHelper.remainingSecondsBeforeSignOut(9 * 60_000L + 35_000L));
        assertEquals(TimeoutAction.SIGN_OUT,
                SessionTimeoutHelper.evaluateForegroundTimeout(10 * 60_000L, true));
        assertEquals(TimeoutAction.NONE,
                SessionTimeoutHelper.evaluateForegroundTimeout(15 * 60_000L, false));

        // Resume from background: < 2m none, 2m..10m lock to SessionCheck, >= 10m full sign out
        assertEquals(TimeoutAction.NONE,
                SessionTimeoutHelper.evaluateResumeTimeout(45_000L, 45_000L));
        assertEquals(TimeoutAction.LOCK_TO_SESSION_CHECK,
                SessionTimeoutHelper.evaluateResumeTimeout(2 * 60_000L, 3 * 60_000L));
        assertEquals(TimeoutAction.SIGN_OUT,
                SessionTimeoutHelper.evaluateResumeTimeout(2 * 60_000L, 10 * 60_000L));
        assertEquals(TimeoutAction.SIGN_OUT,
                SessionTimeoutHelper.evaluateResumeTimeout(10 * 60_000L, 10 * 60_000L));

        // Cold-start persisted wall clock timestamp store
        final java.util.Map<String, Long> fakeTimestamps = new java.util.HashMap<>();
        SessionTimeoutHelper.setTimestampStoreForTest(new SessionTimeoutHelper.TimestampStore() {
            @Override
            public long load(String uid) {
                Long v = fakeTimestamps.get(uid);
                return v != null ? v : 0L;
            }

            @Override
            public void save(String uid, long epochMs) {
                fakeTimestamps.put(uid, epochMs);
            }

            @Override
            public void remove(String uid) {
                fakeTimestamps.remove(uid);
            }
        });
        try {
            long t0 = 1_700_000_000_000L;
            SessionTimeoutHelper.recordActiveWallTime(null, "uid-1", t0);
            assertFalse(SessionTimeoutHelper.isOfflineSessionExpired(
                    SessionTimeoutHelper.getLastActiveWallTime(null, "uid-1"), t0 + 9 * 60_000L));
            assertTrue(SessionTimeoutHelper.isOfflineSessionExpired(
                    SessionTimeoutHelper.getLastActiveWallTime(null, "uid-1"), t0 + 10 * 60_000L));
            SessionTimeoutHelper.clearActiveWallTime(null, "uid-1");
            assertEquals(0L, SessionTimeoutHelper.getLastActiveWallTime(null, "uid-1"));
        } finally {
            SessionTimeoutHelper.setTimestampStoreForTest(null);
        }
    }

    @Test
    public void mockInterbankLookupFeeAndQrParsingWorkCorrectly() {
        List<String> banks = MockInterbankHelper.getAllBankSelectorNames();
        assertTrue(banks.contains(MockInterbankHelper.INTERNAL_BANK_NAME));
        assertTrue(banks.contains("Vietcombank"));
        assertEquals(0.0, MockInterbankHelper.calculateFee(MockInterbankHelper.INTERNAL_BANK_NAME), 0.01);
        assertEquals(11_000.0, MockInterbankHelper.calculateFee("Vietcombank"), 0.01);

        String sampleAcc = MockInterbankHelper.getSampleAccountForBank("Vietcombank");
        assertNotNull(sampleAcc);
        MockInterbankHelper.InterbankRecipient preset =
                MockInterbankHelper.lookupAccount(sampleAcc, "Vietcombank");
        assertNotNull(preset);
        assertEquals("NGUYEN MINH TUAN", preset.getFullName());
        assertTrue(preset.isPresetSample());

        // Valid external 10-digit non-repeating account resolves deterministically
        MockInterbankHelper.InterbankRecipient dyn1 =
                MockInterbankHelper.lookupAccount("1234567890", "BIDV");
        MockInterbankHelper.InterbankRecipient dyn2 =
                MockInterbankHelper.lookupAccount("1234567890", "BIDV");
        assertNotNull(dyn1);
        assertNotNull(dyn2);
        assertEquals(dyn1.getFullName(), dyn2.getFullName());

        // Invalid/repeating test accounts return null
        assertNull(MockInterbankHelper.lookupAccount("0000000000", "Vietcombank"));
        assertNull(MockInterbankHelper.lookupAccount("123", "BIDV"));

        MockInterbankHelper.QrTransferPayload qrInternal =
                MockInterbankHelper.parseQrContent("TDTUBANK|1000001234");
        assertEquals("1000001234", qrInternal.getAccountNumber());
        assertEquals(MockInterbankHelper.INTERNAL_BANK_NAME, qrInternal.getBankName());

        MockInterbankHelper.QrTransferPayload qrInterbank =
                MockInterbankHelper.parseQrContent("INTERBANK|VCB|1029384756|Nguyen Minh Anh");
        assertEquals("1029384756", qrInterbank.getAccountNumber());
        assertEquals("Vietcombank", qrInterbank.getBankName());
    }

    @Test
    public void interestAndMortgageBreakdownsComputeAccurateAmounts() {
        SavingInterestBreakdown bd =
                TransactionAnalyticsHelper.calculateSavingInterest(100_000_000.0, 6.0, 12);
        assertEquals(500_000.0, bd.getMonthlyInterest(), 1.0);
        assertEquals(6_000_000.0, bd.getTermTotalInterest(), 1.0);
        assertEquals(106_000_000.0, bd.getMaturityTotal(), 1.0);

        double early30d = TransactionAnalyticsHelper.calculateEarlyWithdrawalInterest(100_000_000.0, 30);
        double expectedEarly = 100_000_000.0 * 0.005 * 30.0 / 365.0;
        assertEquals(expectedEarly, early30d, 1.0);

        Account mortgage = new Account();
        mortgage.setType(AccountType.MORTGAGE.name());
        mortgage.setLoanAmount(120_000_000.0);
        mortgage.setLoanInterestRate(12.0);
        mortgage.setRemainingMonths(12);
        mortgage.setMonthlyPayment(TransactionAnalyticsHelper.calculateMortgageMonthlyPayment(120_000_000.0, 12.0, 12));

        MortgageInstallmentBreakdown mBd =
                TransactionAnalyticsHelper.calculateMortgageInstallmentBreakdown(mortgage);
        assertEquals(1_200_000.0, mBd.getInterestThisPeriod(), 1.0);
        assertTrue(mBd.getPrincipalThisPeriod() > 0.0);
        assertEquals(mBd.getTotalThisPeriod(), mBd.getPrincipalThisPeriod() + mBd.getInterestThisPeriod(), 1.0);
        assertEquals(120_000_000.0 + 1_200_000.0, mBd.getPayoffTotal(), 1.0);
    }

    @Test
    public void bankingBusinessRulesEnforceAccountPermissionsLimitsAndOtpAttempts() {
        assertNotNull(TransactionAnalyticsHelper.validateTransactionAmount(0.0));
        assertNotNull(TransactionAnalyticsHelper.validateTransactionAmount(-1000.0));
        assertNull(TransactionAnalyticsHelper.validateTransactionAmount(50_000.0));

        Account checking = new Account();
        checking.setType(AccountType.CHECKING.name());
        checking.setActive(true);
        assertNull(TransactionAnalyticsHelper.validateAccountTypePermission(checking, "TRANSFER"));
        assertNull(TransactionAnalyticsHelper.validateAccountTypePermission(checking, "BILL_PAYMENT"));

        Account saving = new Account();
        saving.setType(AccountType.SAVING.name());
        saving.setActive(true);
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(saving, "TRANSFER"));
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(saving, "BILL_PAYMENT"));
        assertNull(TransactionAnalyticsHelper.validateAccountTypePermission(saving, "DEPOSIT"));
        assertNull(TransactionAnalyticsHelper.validateAccountTypePermission(saving, "WITHDRAW"));

        Account mortgage = new Account();
        mortgage.setType(AccountType.MORTGAGE.name());
        mortgage.setActive(true);
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(mortgage, "TRANSFER"));
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(mortgage, "DEPOSIT"));
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(mortgage, "WITHDRAW"));
        assertNotNull(TransactionAnalyticsHelper.validateAccountTypePermission(mortgage, "WITHDRAWAL"));
        assertNull(TransactionAnalyticsHelper.validateAccountTypePermission(mortgage, "PAY_MORTGAGE"));

        assertNull(TransactionAnalyticsHelper.validateDailyTransferLimit(150_000_000.0, 50_000_000.0));
        assertNotNull(TransactionAnalyticsHelper.validateDailyTransferLimit(150_000_000.0, 60_000_000.0));

        assertEquals(5, OtpDeliveryService.MAX_OTP_WRONG_ATTEMPTS);
        assertFalse(OtpDeliveryService.isValidEmailAddress(null));
        assertFalse(OtpDeliveryService.isValidEmailAddress(""));
        assertFalse(OtpDeliveryService.isValidEmailAddress("user@invalid"));
        assertTrue(OtpDeliveryService.isValidEmailAddress("khachhang@tdtu.edu.vn"));

        // Must never silently fall back to local notification when out-of-band email is invalid
        OtpDeliveryService.OtpDeliveryResult invalidEmailRes =
                OtpDeliveryService.deliverOtpBlocking("invalid-email", "123456", "100.000 ₫");
        assertFalse(invalidEmailRes.isDelivered());
        assertTrue(invalidEmailRes.getNotice().contains("SmartOTP"));

        PendingTransactionHolder holder = new PendingTransactionHolder();
        holder.set(new PendingAction.PayMortgage(
                "m-1", "3000001111", "c-1", false, 10_000_000.0, "Thanh toán kỳ trả góp vay 3000001111"
        ));
        PendingAction peeked = holder.get();
        assertTrue(peeked instanceof PendingAction.PayMortgage);
        holder.clear();
        assertNull(holder.get());
    }

    @Test
    public void smartOtpSoftTokenDeviceBindingAndWeakPinPolicyWorkAccurately() {
        assertEquals(5, SecurityCryptoHelper.MAX_PIN_ATTEMPTS);

        // Weak / trivial PINs must be rejected
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("12345"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("000000"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("111111"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("123456"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("654321"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("121212"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("112233"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("123123"));
        assertNotNull(SecurityCryptoHelper.validateSmartOtpPinFormat("258046", "258046"));

        assertNull(SecurityCryptoHelper.validateSmartOtpPinFormat("258046"));
        assertNull(SecurityCryptoHelper.validateSmartOtpPinFormat("739152", "258046"));

        // Device seed binding + HMAC-SHA256 30s dynamic SmartOTP
        final java.util.Map<String, String> fakeSeeds = new java.util.HashMap<>();
        SecurityCryptoHelper.setDeviceSeedStoreForTest(new SecurityCryptoHelper.DeviceSeedStore() {
            @Override
            public String load(String uid) {
                return fakeSeeds.get(uid);
            }

            @Override
            public void save(String uid, String serialized) {
                fakeSeeds.put(uid, serialized);
            }

            @Override
            public void remove(String uid) {
                fakeSeeds.remove(uid);
            }
        });
        try {
            SecurityCryptoHelper.DeviceCredentials dev1 =
                    SecurityCryptoHelper.enrollLocalSmartOtpDevice(null, "uid-smart-1");
            assertTrue(SecurityCryptoHelper.isSmartOtpBoundToThisDevice(null, "uid-smart-1", dev1.getDeviceId()));
            assertFalse(SecurityCryptoHelper.isSmartOtpBoundToThisDevice(null, "uid-smart-1", "DEV-OTHERDEVICE"));

            long epoch = 1_700_000_100L;
            SecurityCryptoHelper.SmartOtpToken token = SecurityCryptoHelper.generateDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "258046", 2_500_000.0, "1012345678", epoch
            );
            assertEquals(6, token.getCode().length());
            assertNotEquals("258046", token.getCode());
            assertTrue(token.getRemainingSeconds() >= 1 && token.getRemainingSeconds() <= 30);

            assertTrue(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "258046", 2_500_000.0, "1012345678", token.getCode(), epoch
            ));
            // Window rollover tolerance (previous 30s slice accepted)
            assertTrue(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "258046", 2_500_000.0, "1012345678", token.getCode(), epoch + 30L
            ));
            // Expired after 2 steps
            assertFalse(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "258046", 2_500_000.0, "1012345678", token.getCode(), epoch + 70L
            ));
            // Transaction-bound & PIN-bound & Device-bound checks
            assertFalse(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "258046", 9_900_000.0, "1012345678", token.getCode(), epoch
            ));
            assertFalse(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", dev1.getSecretHex(), "739152", 2_500_000.0, "1012345678", token.getCode(), epoch
            ));
            assertFalse(SecurityCryptoHelper.verifyDynamicSmartOtp(
                    "uid-smart-1", "0000", "258046", 2_500_000.0, "1012345678", token.getCode(), epoch
            ));
        } finally {
            SecurityCryptoHelper.setDeviceSeedStoreForTest(null);
        }
    }

    @Test
    public void officerAccountOpeningDuplicateCheckAndSavingInterestCooldownWorkAccurately() {
        long nowMs = 1_700_000_000_000L;
        long oneDayMs = 86_400_000L;

        Account saving = new Account();
        saving.setType(AccountType.SAVING.name());
        saving.setActive(true);
        saving.setBalance(50_000_000.0);
        saving.setInterestRate(6.5);
        assertNull(TransactionAnalyticsHelper.validateSavingInterestCredit(saving, nowMs));

        saving.setLastInterestCreditedAt(new Timestamp(new Date(nowMs - 5L * oneDayMs)));
        assertNotNull(TransactionAnalyticsHelper.validateSavingInterestCredit(saving, nowMs));

        saving.setLastInterestCreditedAt(new Timestamp(new Date(nowMs - 29L * oneDayMs)));
        assertNull(TransactionAnalyticsHelper.validateSavingInterestCredit(saving, nowMs));

        User u1 = new User();
        u1.setUid("u1");
        u1.setFullName("Nguyen Van A");
        u1.setNationalId("079200000111");
        u1.setPhoneNumber("0901111222");
        u1.setActive(true);

        User u2SameId = new User();
        u2SameId.setUid("u2");
        u2SameId.setFullName("Tran Van B");
        u2SameId.setNationalId("079200000111");
        u2SameId.setPhoneNumber("0903333444");
        assertNotNull(TransactionAnalyticsHelper.validateDuplicateCustomerIdentity(
                Collections.singletonList(u1), u2SameId
        ));

        u2SameId.setNationalId("079200000222");
        u2SameId.setPhoneNumber("0901111222");
        assertNotNull(TransactionAnalyticsHelper.validateDuplicateCustomerIdentity(
                Collections.singletonList(u1), u2SameId
        ));

        u2SameId.setPhoneNumber("0903333444");
        assertNull(TransactionAnalyticsHelper.validateDuplicateCustomerIdentity(
                Collections.singletonList(u1), u2SameId
        ));

        User lockedUser = new User(u1);
        lockedUser.setActive(false);
        assertNotNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                lockedUser, AccountType.CHECKING, 1_000_000.0, 0.0, null, ""
        ));

        User noIdUser = new User(u1);
        noIdUser.setNationalId("");
        assertNotNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                noIdUser, AccountType.CHECKING, 1_000_000.0, 0.0, null, ""
        ));

        // Mortgage disbursement must go to Checking or be 0, and cannot exceed loanAmount
        assertNotNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                u1, AccountType.MORTGAGE, 100_000_000.0, 200_000_000.0, 8.5, ""
        ));
        assertNotNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                u1, AccountType.MORTGAGE, 250_000_000.0, 200_000_000.0, 8.5, "checking-1"
        ));
        assertNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                u1, AccountType.MORTGAGE, 200_000_000.0, 200_000_000.0, 8.5, "checking-1"
        ));
        assertNull(TransactionAnalyticsHelper.validateAccountOpeningRequest(
                u1, AccountType.MORTGAGE, 0.0, 200_000_000.0, 8.5, ""
        ));
    }
}
