package com.tdtu.bankingapp.data.model;

import com.google.firebase.Timestamp;

public class Beneficiary {
    private String id = "";
    private String ownerUserId = "";
    private String accountNumber = "";
    private String recipientName = "";
    private String bankName = "TDTU Bank";
    private Timestamp updatedAt = Timestamp.now();

    public Beneficiary() {
    }

    public Beneficiary(String id, String ownerUserId, String accountNumber, String recipientName, String bankName, Timestamp updatedAt) {
        this.id = id != null ? id : "";
        this.ownerUserId = ownerUserId != null ? ownerUserId : "";
        this.accountNumber = accountNumber != null ? accountNumber : "";
        this.recipientName = recipientName != null ? recipientName : "";
        this.bankName = bankName != null ? bankName : "TDTU Bank";
        this.updatedAt = updatedAt != null ? updatedAt : Timestamp.now();
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id != null ? id : ""; }

    public String getOwnerUserId() { return ownerUserId; }
    public void setOwnerUserId(String ownerUserId) { this.ownerUserId = ownerUserId != null ? ownerUserId : ""; }

    public String getAccountNumber() { return accountNumber; }
    public void setAccountNumber(String accountNumber) { this.accountNumber = accountNumber != null ? accountNumber : ""; }

    public String getRecipientName() { return recipientName; }
    public void setRecipientName(String recipientName) { this.recipientName = recipientName != null ? recipientName : ""; }

    public String getBankName() { return bankName; }
    public void setBankName(String bankName) { this.bankName = bankName != null ? bankName : "TDTU Bank"; }

    public Timestamp getUpdatedAt() { return updatedAt; }
    public void setUpdatedAt(Timestamp updatedAt) {
        this.updatedAt = updatedAt != null ? updatedAt : Timestamp.now();
    }
}
