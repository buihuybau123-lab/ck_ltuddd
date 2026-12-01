package com.tdtu.bankingapp.data.model;

import androidx.annotation.NonNull;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.PropertyName;

public class Bill {
    private String billId = "";
    private String userId = "";
    private String type = "";
    private String provider = "";
    private String accountCode = "";
    private String details = "";
    private double amount = 0.0;
    private boolean paid = false;
    private Timestamp dueDate = null;
    private Timestamp paidAt = null;

    public Bill() {
    }

    public Bill(@NonNull Bill other) {
        this.billId = other.billId;
        this.userId = other.userId;
        this.type = other.type;
        this.provider = other.provider;
        this.accountCode = other.accountCode;
        this.details = other.details;
        this.amount = other.amount;
        this.paid = other.paid;
        this.dueDate = other.dueDate;
        this.paidAt = other.paidAt;
    }

    public String getBillId() { return billId; }
    public void setBillId(String billId) { this.billId = billId != null ? billId : ""; }

    public String getUserId() { return userId; }
    public void setUserId(String userId) { this.userId = userId != null ? userId : ""; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type != null ? type : ""; }

    public String getProvider() { return provider; }
    public void setProvider(String provider) { this.provider = provider != null ? provider : ""; }

    public String getAccountCode() { return accountCode; }
    public void setAccountCode(String accountCode) { this.accountCode = accountCode != null ? accountCode : ""; }

    public String getDetails() { return details; }
    public void setDetails(String details) { this.details = details != null ? details : ""; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    @PropertyName("paid")
    public boolean isPaid() { return paid; }
    @PropertyName("paid")
    public void setPaid(boolean paid) { this.paid = paid; }

    public Timestamp getDueDate() { return dueDate; }
    public void setDueDate(Timestamp dueDate) { this.dueDate = dueDate; }

    public Timestamp getPaidAt() { return paidAt; }
    public void setPaidAt(Timestamp paidAt) { this.paidAt = paidAt; }
}
