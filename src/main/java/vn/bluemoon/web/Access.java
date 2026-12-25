package vn.bluemoon.web;

/**
 * Ngữ cảnh của người dùng đang đăng nhập: vai trò và phạm vi tổ dân phố.
 * Vai trò lưu trong bảng app_user không có tiền tố ROLE_ (ADMIN, CASHIER, LEADER);
 * Spring Security cấp quyền ROLE_ADMIN, ROLE_CASHIER, ROLE_LEADER ở lớp cấu hình.
 */
public final class Access {

    public static final String ADMIN = "ADMIN";
    public static final String CASHIER = "CASHIER";
    public static final String LEADER = "LEADER";

    private final String username;
    private final String fullName;
    private final String role;
    private final String area;

    public Access(String username, String fullName, String role, String area) {
        this.username = username;
        this.fullName = fullName;
        this.role = role == null ? "" : role;
        this.area = area;
    }

    public String getUsername() { return username; }
    public String getFullName() { return fullName; }
    public String getRole() { return role; }
    public String getArea() { return area; }

    public boolean isAdmin() { return ADMIN.equals(role); }
    public boolean isCashier() { return CASHIER.equals(role); }
    public boolean isLeader() { return LEADER.equals(role); }

    /**
     * Tổ trưởng chỉ thấy hộ thuộc tổ mình phụ trách. Nếu tài khoản tổ trưởng chưa
     * được gán tổ thì trả về chuỗi rỗng để không khớp bất kỳ hộ nào.
     */
    public String getScopeArea() {
        if (!isLeader()) {
            return null;
        }
        return area == null || area.isBlank() ? "\u0000" : area;
    }

    /** Tổ trưởng và thủ quỹ không được sửa dữ liệu hộ/nhân khẩu (SRS UC002, UC005-UC009). */
    public boolean isReadOnly() { return !isAdmin(); }

    public boolean canEditPeople() { return isAdmin(); }

    public boolean canManageAccounts() { return isAdmin(); }

    /** Kiểm tra phạm vi dữ liệu của một hộ trước khi cho xem/sửa. */
    public boolean canSee(String householdArea) {
        if (!isLeader()) {
            return true;
        }
        return area != null && !area.isBlank() && area.equals(householdArea);
    }

    public String getRoleLabel() { return roleLabel(role); }

    public static String roleLabel(String role) {
        if (ADMIN.equals(role)) return "Quản trị viên BQL";
        if (CASHIER.equals(role)) return "Thủ quỹ";
        if (LEADER.equals(role)) return "Tổ trưởng dân phố";
        return role == null ? "" : role;
    }
}
