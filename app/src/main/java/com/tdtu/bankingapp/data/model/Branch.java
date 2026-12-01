package com.tdtu.bankingapp.data.model;

public class Branch {
    private String branchId = "";
    private String name = "";
    private String address = "";
    private double lat = 0.0;
    private double lng = 0.0;
    private String phone = "";
    private String openHours = "08:00 - 17:00";

    public Branch() {
    }

    public Branch(String branchId, String name, String address, double lat, double lng) {
        this.branchId = branchId != null ? branchId : "";
        this.name = name != null ? name : "";
        this.address = address != null ? address : "";
        this.lat = lat;
        this.lng = lng;
    }

    public Branch(String branchId, String name, String address, double lat, double lng, String phone, String openHours) {
        this(branchId, name, address, lat, lng);
        this.phone = phone != null ? phone : "";
        this.openHours = openHours != null ? openHours : "08:00 - 17:00";
    }

    public String getBranchId() { return branchId; }
    public void setBranchId(String branchId) { this.branchId = branchId != null ? branchId : ""; }

    public String getName() { return name; }
    public void setName(String name) { this.name = name != null ? name : ""; }

    public String getAddress() { return address; }
    public void setAddress(String address) { this.address = address != null ? address : ""; }

    public double getLat() { return lat; }
    public void setLat(double lat) { this.lat = lat; }

    public double getLng() { return lng; }
    public void setLng(double lng) { this.lng = lng; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone != null ? phone : ""; }

    public String getOpenHours() { return openHours; }
    public void setOpenHours(String openHours) { this.openHours = openHours != null ? openHours : "08:00 - 17:00"; }
}
