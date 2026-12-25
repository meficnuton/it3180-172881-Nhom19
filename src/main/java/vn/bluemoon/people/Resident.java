package vn.bluemoon.people;

import java.time.LocalDate;

/** Một dòng nhân khẩu. */
public class Resident {

    private long id;
    private long householdId;
    private String fullName;
    private String identityNo;
    private LocalDate birthDate;
    private String phone;
    private String status;
    private String gender;
    private String registrationType;
    private String householdCode;
    private String apartment;
    private String area;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public long getHouseholdId() { return householdId; }
    public void setHouseholdId(long householdId) { this.householdId = householdId; }

    public String getFullName() { return fullName; }
    public void setFullName(String fullName) { this.fullName = fullName; }

    public String getIdentityNo() { return identityNo; }
    public void setIdentityNo(String identityNo) { this.identityNo = identityNo; }

    public LocalDate getBirthDate() { return birthDate; }
    public void setBirthDate(LocalDate birthDate) { this.birthDate = birthDate; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public String getStatus() { return status; }
    public void setStatus(String status) { this.status = status; }

    public String getGender() { return gender; }
    public void setGender(String gender) { this.gender = gender; }

    public String getRegistrationType() { return registrationType; }
    public void setRegistrationType(String registrationType) { this.registrationType = registrationType; }

    public String getHouseholdCode() { return householdCode; }
    public void setHouseholdCode(String householdCode) { this.householdCode = householdCode; }

    public String getApartment() { return apartment; }
    public void setApartment(String apartment) { this.apartment = apartment; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }
}
