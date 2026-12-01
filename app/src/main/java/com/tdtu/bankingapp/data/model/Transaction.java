package com.tdtu.bankingapp.data.model;

import androidx.annotation.NonNull;
import com.google.firebase.Timestamp;
import java.util.Locale;

public class Transaction {
    private String txId = "";
    private String fromAccountId = "";
    private String fromAccountNumber = "";
    private String senderName = "";
    private String toAccountId = "";
    private String toAccountNumber = "";
    private String receiverName = "";
    private String toBankName = "TDTU Bank";
    private double amount = 0.0;
    private double fee = 0.0;
    private String type = TransactionType.TRANSFER.name();
    private String status = TransactionStatus.PENDING.name();
    private String description = "";
    private String otp = "";
    private Timestamp timestamp = Timestamp.now();

    public Transaction() {
    }

    public Transaction(@NonNull Transaction other) {
        this.txId = other.txId;
        this.fromAccountId = other.fromAccountId;
        this.fromAccountNumber = other.fromAccountNumber;
        this.senderName = other.senderName;
        this.toAccountId = other.toAccountId;
        this.toAccountNumber = other.toAccountNumber;
        this.receiverName = other.receiverName;
        this.toBankName = other.toBankName;
        this.amount = other.amount;
        this.fee = other.fee;
        this.type = other.type;
        this.status = other.status;
        this.description = other.description;
        this.otp = other.otp;
        this.timestamp = other.timestamp != null ? other.timestamp : Timestamp.now();
    }

    @NonNull
    public TransactionType toType() {
        try {
            return TransactionType.valueOf(type.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return TransactionType.OTHER;
        }
    }

    @NonNull
    public TransactionStatus toStatus() {
        try {
            return TransactionStatus.valueOf(status.trim().toUpperCase(Locale.ROOT));
        } catch (Exception e) {
            return TransactionStatus.PENDING;
        }
    }

    public String getTxId() { return txId; }
    public void setTxId(String txId) { this.txId = txId != null ? txId : ""; }

    public String getFromAccountId() { return fromAccountId; }
    public void setFromAccountId(String fromAccountId) { this.fromAccountId = fromAccountId != null ? fromAccountId : ""; }

    public String getFromAccountNumber() { return fromAccountNumber; }
    public void setFromAccountNumber(String fromAccountNumber) { this.fromAccountNumber = fromAccountNumber != null ? fromAccountNumber : ""; }

    public String getSenderName() { return senderName; }
    public void setSenderName(String senderName) { this.senderName = senderName != null ? senderName : ""; }

    public String getToAccountId() { return toAccountId; }
    public void setToAccountId(String toAccountId) { this.toAccountId = toAccountId != null ? toAccountId : ""; }

    public String getToAccountNumber() { return toAccountNumber; }
    public void setToAccountNumber(String toAccountNumber) { this.toAccountNumber = toAccountNumber != null ? toAccountNumber : ""; }

    public String getReceiverName() { return receiverName; }
    public void setReceiverName(String receiverName) { this.receiverName = receiverName != null ? receiverName : ""; }

    public String getToBankName() { return toBankName; }
    public void setToBankName(String toBankName) { this.toBankName = toBankName != null ? toBankName : "TDTU Bank"; }

    public double getAmount() { return amount; }
    public void setAmount(double amount) { this.amount = amount; }

    public double getFee() { return fee; }
    public void setFee(double fee) { this.fee = fee; }

    public String getType() { return type; }
    public void setType(String type) { this.type = type != null ? type : TransactionType.TRANSFER.name(); }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status != null ? status : TransactionStatus.PENDING.name(); }

    public String getDescription() { return description; }
    public void setDescription(String description) { this.description = description != null ? description : ""; }

    public String getOtp() { return otp; }
    public void setOtp(String otp) { this.otp = otp != null ? otp : ""; }

    public Timestamp getTimestamp() { return timestamp; }
    public void setTimestamp(Timestamp timestamp) {
        this.timestamp = timestamp != null ? timestamp : Timestamp.now();
    }
}
