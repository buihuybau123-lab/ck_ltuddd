package com.tdtu.bankingapp.data.model;

import androidx.annotation.NonNull;
import com.google.firebase.Timestamp;
import com.google.firebase.firestore.PropertyName;
import java.util.ArrayList;
import java.util.List;

public class User {
    private String uid = "";
    private String fullName = "";
    private String email = "";
    private String phoneNumber = "";
    private String role = UserRole.CUSTOMER.name();
    private String faceImageUrl = "";
    private boolean ekycVerified = false;
    private String nationalId = "";
    private String address = "";
    private String dateOfBirth = "";
    private String smartOtpPinHash = "";
    private String smartOtpDeviceId = "";
    private int smartOtpFailedAttempts = 0;
    private boolean smartOtpLocked = false;
    private List<Double> faceVector = new ArrayList<>();
    private boolean fingerprintEnabled = false;
    private long fingerprintRegisteredAt = 0L;
    private String fingerprintPublicKey = "";
    private boolean active = true;
    private Timestamp createdAt = Timestamp.now();

    public User() {
    }

    public User(@NonNull User other) {
        this.uid = other.uid;
        this.fullName = other.fullName;
        this.email = other.email;
        this.phoneNumber = other.phoneNumber;
        this.role = other.role;
        this.faceImageUrl = other.faceImageUrl;
        this.ekycVerified = other.ekycVerified;
        this.nationalId = other.nationalId;
        this.address = other.address;
        this.dateOfBirth = other.dateOfBirth;
        this.smartOtpPinHash = other.smartOtpPinHash;
        this.smartOtpDeviceId = other.smartOtpDeviceId;
        this.smartOtpFailedAttempts = other.smartOtpFailedAttempts;
        this.smartOtpLocked = other.smartOtpLocked;
        this.faceVector = other.faceVector != null ? new ArrayList<>(other.faceVector) : new ArrayList<>();
        this.fingerprintEnabled = other.fingerprintEnabled;
        this.fingerprintRegisteredAt = other.fingerprintRegisteredAt;
        this.fingerprintPublicKey = other.fingerprintPublicKey;
        this.active = other.active;
        this.createdAt = other.createdAt != null ? other.createdAt : Timestamp.now();
    }

    @NonNull
    public UserRole toRole() {
        try {
            return UserRole.valueOf(role);
        } catch (Exception e) {
            return UserRole.CUSTOMER;
        }
    }

    public String getUid() { return uid; }
    public void setUid(String uid) { this.uid = uid != null ? uid : ""; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName != null ? fullName : ""; }

    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email != null ? email : ""; }

    public String getPhoneNumber() { return phoneNumber; }
    public void setPhoneNumber(String phoneNumber) { this.phoneNumber = phoneNumber != null ? phoneNumber : ""; }

    public String getRole() { return role; }
    public void setRole(String role) { this.role = role != null ? role : UserRole.CUSTOMER.name(); }

    public String getFaceImageUrl() { return faceImageUrl; }
    public void setFaceImageUrl(String faceImageUrl) { this.faceImageUrl = faceImageUrl != null ? faceImageUrl : ""; }

    @PropertyName("ekycVerified")
    public boolean isEkycVerified() { return ekycVerified; }
    @PropertyName("ekycVerified")
    public void setEkycVerified(boolean ekycVerified) { this.ekycVerified = ekycVerified; }

    public String getNationalId() { return nationalId; }
    public void setNationalId(String nationalId) { this.nationalId = nationalId != null ? nationalId : ""; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address != null ? address : ""; }

    public String getDateOfBirth() { return dateOfBirth; }
    public void setDateOfBirth(String dateOfBirth) { this.dateOfBirth = dateOfBirth != null ? dateOfBirth : ""; }

    public String getSmartOtpPinHash() { return smartOtpPinHash; }
    public void setSmartOtpPinHash(String smartOtpPinHash) { this.smartOtpPinHash = smartOtpPinHash != null ? smartOtpPinHash : ""; }

    public String getSmartOtpDeviceId() { return smartOtpDeviceId; }
    public void setSmartOtpDeviceId(String smartOtpDeviceId) {
        this.smartOtpDeviceId = smartOtpDeviceId != null ? smartOtpDeviceId : "";
    }

    public int getSmartOtpFailedAttempts() { return smartOtpFailedAttempts; }
    public void setSmartOtpFailedAttempts(int smartOtpFailedAttempts) {
        this.smartOtpFailedAttempts = Math.max(0, smartOtpFailedAttempts);
    }

    @PropertyName("smartOtpLocked")
    public boolean isSmartOtpLocked() { return smartOtpLocked; }
    @PropertyName("smartOtpLocked")
    public void setSmartOtpLocked(boolean smartOtpLocked) { this.smartOtpLocked = smartOtpLocked; }

    public List<Double> getFaceVector() { return faceVector; }
    public void setFaceVector(List<Double> faceVector) {
        this.faceVector = faceVector != null ? new ArrayList<>(faceVector) : new ArrayList<>();
    }

    @PropertyName("fingerprintEnabled")
    public boolean isFingerprintEnabled() { return fingerprintEnabled; }
    @PropertyName("fingerprintEnabled")
    public void setFingerprintEnabled(boolean fingerprintEnabled) { this.fingerprintEnabled = fingerprintEnabled; }

    public long getFingerprintRegisteredAt() { return fingerprintRegisteredAt; }
    public void setFingerprintRegisteredAt(long fingerprintRegisteredAt) {
        this.fingerprintRegisteredAt = fingerprintRegisteredAt;
    }

    public String getFingerprintPublicKey() { return fingerprintPublicKey; }
    public void setFingerprintPublicKey(String fingerprintPublicKey) {
        this.fingerprintPublicKey = fingerprintPublicKey != null ? fingerprintPublicKey : "";
    }

    @PropertyName("active")
    public boolean isActive() { return active; }
    @PropertyName("active")
    public void setActive(boolean active) { this.active = active; }

    public Timestamp getCreatedAt() { return createdAt; }
    public void setCreatedAt(Timestamp createdAt) {
        this.createdAt = createdAt != null ? createdAt : Timestamp.now();
    }
}
