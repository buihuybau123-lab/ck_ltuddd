package com.tdtu.bankingapp.data.model;

import androidx.annotation.NonNull;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.PropertyName;

public class Account {
    private String accountId = "";
    private String userId = "";
    private String accountNumber = "";
    private String type = AccountType.CHECKING.name();
    private double balance = 0.0;

    private double interestRate = 0.0;
    private int savingTermMonths = 0;
    private Timestamp savingStartDate = null;
    private Timestamp savingMaturityDate = null;
    private Timestamp lastInterestCreditedAt = null;

    private double loanAmount = 0.0;
    private double monthlyPayment = 0.0;
    private int remainingMonths = 0;
    private double loanInterestRate = 0.0;

    private boolean active = true;
    private Timestamp createdAt = Timestamp.now();

    public Account() {
    }

    public Account(@NonNull Account other) {
        this.accountId = other.accountId;
        this.userId = other.userId;
        this.accountNumber = other.accountNumber;
        this.type = other.type;
        this.balance = other.balance;
        this.interestRate = other.interestRate;
        this.savingTermMonths = other.savingTermMonths;
        this.savingStartDate = other.savingStartDate;
        this.savingMaturityDate = other.savingMaturityDate;
        this.lastInterestCreditedAt = other.lastInterestCreditedAt;
        this.loanAmount = other.loanAmount;
        this.monthlyPayment = other.monthlyPayment;
        this.remainingMonths = other.remainingMonths;
        this.loanInterestRate = other.loanInterestRate;
        this.active = other.active;
        this.createdAt = other.createdAt != null ? other.createdAt : Timestamp.now();
    }

    @NonNull
    public AccountType toAccountType() {
        try {
            return AccountType.valueOf(type);
        } catch (Exception e) {
            return AccountType.CHECKING;
        }
    }

    public double monthlyProfit() {
        if (toAccountType() == AccountType.SAVING) {
            return balance * (interestRate / 100.0) / 12.0;
        }
        return 0.0;
    }

    /** Returns the account creation epoch millis, falling back to savingStartDate if createdAt is missing. */
    public long resolveOpenedAtMillis() {
        if (createdAt != null) {
            return createdAt.toDate().getTime();
        }
        if (savingStartDate != null) {
            return savingStartDate.toDate().getTime();
        }
        return 0L;
    }

    public String getAccountId() { return accountId; }
    public void setAccountId(String accountId) { this.accountId = accountId != null ? accountId : ""; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId != null ? userId : ""; }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber != null ? accountNumber : ""; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type != null ? type : AccountType.CHECKING.name(); }

    public double getBalance() { return balance; }
    public void setBalance(double balance) { this.balance = balance; }

    public double getInterestRate() { return interestRate; }
    public void setInterestRate(double interestRate) { this.interestRate = interestRate; }

    public int getSavingTermMonths() { return savingTermMonths; }
    public void setSavingTermMonths(int savingTermMonths) { this.savingTermMonths = savingTermMonths; }

    public Timestamp getSavingStartDate() { return savingStartDate; }
    public void setSavingStartDate(Timestamp savingStartDate) { this.savingStartDate = savingStartDate; }

    public Timestamp getSavingMaturityDate() { return savingMaturityDate; }
    public void setSavingMaturityDate(Timestamp savingMaturityDate) { this.savingMaturityDate = savingMaturityDate; }

    public Timestamp getLastInterestCreditedAt() { return lastInterestCreditedAt; }
    public void setLastInterestCreditedAt(Timestamp lastInterestCreditedAt) {
        this.lastInterestCreditedAt = lastInterestCreditedAt;
    }

    public double getLoanAmount() { return loanAmount; }
    public void setLoanAmount(double loanAmount) { this.loanAmount = loanAmount; }

    public double getMonthlyPayment() { return monthlyPayment; }
    public void setMonthlyPayment(double monthlyPayment) { this.monthlyPayment = monthlyPayment; }

    public int getRemainingMonths() { return remainingMonths; }
    public void setRemainingMonths(int remainingMonths) { this.remainingMonths = remainingMonths; }

    public double getLoanInterestRate() { return loanInterestRate; }
    public void setLoanInterestRate(double loanInterestRate) { this.loanInterestRate = loanInterestRate; }

    @PropertyName("active")
    public boolean isActive() { return active; }
    @PropertyName("active")
    public void setActive(boolean active) { this.active = active; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt != null ? createdAt : Timestamp.now();
    }
}
