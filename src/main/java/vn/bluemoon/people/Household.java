package vn.bluemoon.people;

import java.math.BigDecimal;

/** Một dòng hộ gia đình đọc từ CSDL (kèm số nhân khẩu đang ở để hiển thị). */
public class Household {

    private long id;
    private String code;
    private String apartment;
    private String ownerName;
    private BigDecimal areaSqm;
    private String area;
    private Integer floorNo;
    private String phone;
    private boolean active;
    private long stayingCount;

    public long getId() { return id; }
    public void setId(long id) { this.id = id; }

    public String getCode() { return code; }
    public void setCode(String code) { this.code = code; }

    public String getApartment() { return apartment; }
    public void setApartment(String apartment) { this.apartment = apartment; }

    public String getOwnerName() { return ownerName; }
    public void setOwnerName(String ownerName) { this.ownerName = ownerName; }

    public BigDecimal getAreaSqm() { return areaSqm; }
    public void setAreaSqm(BigDecimal areaSqm) { this.areaSqm = areaSqm; }

    public String getArea() { return area; }
    public void setArea(String area) { this.area = area; }

    public Integer getFloorNo() { return floorNo; }
    public void setFloorNo(Integer floorNo) { this.floorNo = floorNo; }

    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }

    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }

    public long getStayingCount() { return stayingCount; }
    public void setStayingCount(long stayingCount) { this.stayingCount = stayingCount; }

    public String getStateLabel() { return active ? "\u0110ang c\u01b0 tr\u00fa" : "\u0110\u00e3 chuy\u1ec3n \u0111i"; }
}
