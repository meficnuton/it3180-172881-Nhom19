package vn.bluemoon.people;

import java.time.LocalDate;
import java.time.LocalDateTime;

/** Một mốc biến động cư trú hiển thị trên dòng thời gian (timeline). */
public class ChangeEntry {

    private long id;
    private long residentId;
    private String residentName;
    private String identityNo;
    private String changeType;
    private LocalDate changedOn;
    private LocalDate untilDate;
    public LocalDate getUntilDate(){return untilDate;}
    public void setUntilDate(LocalDate value){untilDate=value;}
    private String note;
    private long householdId;
    private String householdCode;
    private String apartment;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getResidentId() { return residentId; }
    public void setResidentId(long residentId) { this.residentId = residentId; }

    public String getResidentName() { return residentName; }
    public void setResidentName(String residentName) { this.residentName = residentName; }

    public String getIdentityNo() { return identityNo; }
    public void setIdentityNo(String identityNo) { this.identityNo = identityNo; }

    public String getChangeType() { return changeType; }
    public void setChangeType(String changeType) { this.changeType = changeType; }

    public LocalDate getChangedOn() { return changedOn; }
    public void setChangedOn(LocalDate changedOn) { this.changedOn = changedOn; }

    public String getNote() { return note; }
    public void setNote(String note) { this.note = note; }

    public long getHouseholdId() { return householdId; }
    public void setHouseholdId(long householdId) { this.householdId = householdId; }

    public String getHouseholdCode() { return householdCode; }
    public void setHouseholdCode(String householdCode) { this.householdCode = householdCode; }

    public String getApartment() { return apartment; }
    public void setApartment(String apartment) { this.apartment = apartment; }

    /** Chỉ dùng cho sắp xếp hiển thị, không lưu xuống CSDL. */
    public LocalDateTime getStamp() {
        return changedOn == null ? null : changedOn.atStartOfDay();
    }
}
