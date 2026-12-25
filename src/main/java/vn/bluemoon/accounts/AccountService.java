package vn.bluemoon.accounts;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * UC003 - UC004: hồ sơ cá nhân, đổi mật khẩu và quản trị tài khoản nhân sự.
 * Mật khẩu chỉ lưu dạng băm BCrypt; không có truy vấn nào đọc chuỗi băm ra giao diện.
 */
@Service
public class AccountService {

    /** Bản ghi tài khoản hiển thị trên màn hình quản trị (không chứa mật khẩu). */
    public static class Account {
        private long id;
        private String username;
        private String fullName;
        private String role;
        private String area;
        private boolean enabled;
        private int failedAttempts;
        private LocalDateTime lockedUntil;

        public long getId() { return id; }
        public void setId(long id) { this.id = id; }

        public String getUsername() { return username; }
        public void setUsername(String username) { this.username = username; }

        public String getFullName() { return fullName; }
        public void setFullName(String fullName) { this.fullName = fullName; }

        public String getRole() { return role; }
        public void setRole(String role) { this.role = role; }

        public String getArea() { return area; }
        public void setArea(String area) { this.area = area; }

        public boolean isEnabled() { return enabled; }
        public void setEnabled(boolean enabled) { this.enabled = enabled; }

        public int getFailedAttempts() { return failedAttempts; }
        public void setFailedAttempts(int failedAttempts) { this.failedAttempts = failedAttempts; }

        public LocalDateTime getLockedUntil() { return lockedUntil; }
        public void setLockedUntil(LocalDateTime lockedUntil) { this.lockedUntil = lockedUntil; }

        public boolean isTempLocked() {
            return lockedUntil != null && lockedUntil.isAfter(LocalDateTime.now());
        }

        public String getStateLabel() {
            if (!enabled) {
                return "Đã khóa";
            }
            return isTempLocked() ? "Đang khóa tạm" : "Đang hoạt động";
        }

        public String getRoleLabel() {
            return vn.bluemoon.web.Access.roleLabel(role);
        }

        public String getScopeLabel() {
            return "LEADER".equals(role) && area != null && !area.isBlank() ? getRoleLabel() + " (" + area + ")" : getRoleLabel();
        }
    }

    private static final RowMapper<Account> MAPPER = (rs, i) -> {
        Account a = new Account();
        a.setId(rs.getLong("id"));
        a.setUsername(rs.getString("username"));
        a.setFullName(rs.getString("full_name"));
        a.setRole(rs.getString("role"));
        a.setArea(rs.getString("area"));
        a.setEnabled(rs.getBoolean("enabled"));
        a.setFailedAttempts(rs.getInt("failed_attempts"));
        Timestamp locked = rs.getTimestamp("locked_until");
        a.setLockedUntil(locked == null ? null : locked.toLocalDateTime());
        return a;
    };

    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;

    @Autowired
    public AccountService(JdbcTemplate jdbc, ObjectProvider<PasswordEncoder> encoderProvider) {
        this.jdbc = jdbc;
        PasswordEncoder provided = encoderProvider.getIfAvailable();
        this.encoder = provided != null ? provided : new BCryptPasswordEncoder();
    }

    AccountService(JdbcTemplate jdbc, PasswordEncoder encoder) {
        this.jdbc = jdbc;
        this.encoder = encoder;
    }

    // ------------------------------------------------------------------ đọc

    public Account byUsername(String username) {
        List<Account> rows = jdbc.query("SELECT * FROM app_user WHERE username = ?", MAPPER, username);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public Account byId(long id) {
        List<Account> rows = jdbc.query("SELECT * FROM app_user WHERE id = ?", MAPPER, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public List<Account> list(String role, String state) {
        StringBuilder sql = new StringBuilder("SELECT * FROM app_user WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (role != null && !role.isBlank()) {
            sql.append(" AND role = ?");
            args.add(role);
        }
        if ("active".equals(state)) {
            sql.append(" AND enabled = TRUE");
        } else if ("locked".equals(state)) {
            sql.append(" AND enabled = FALSE");
        }
        sql.append(" ORDER BY role, username");
        return jdbc.query(sql.toString(), MAPPER, args.toArray());
    }

    public boolean usernameTaken(String username, Long excludeId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM app_user WHERE username = ? AND (? IS NULL OR id <> ?)",
                Integer.class, username, excludeId, excludeId);
        return count != null && count > 0;
    }

    /** Danh mục tổ dân phố để gán phạm vi cho tài khoản Tổ trưởng. */
    public List<String> areas() {
        return jdbc.queryForList(
                "SELECT DISTINCT area FROM household WHERE area IS NOT NULL AND area <> '' ORDER BY area",
                String.class);
    }

    // ------------------------------------------------------------------ ghi

    public long create(String username, String fullName, String role, String area, String rawPassword) {
        String hash = encoder.encode(rawPassword);
        jdbc.update("INSERT INTO app_user(username, password_hash, full_name, role, area, enabled, "
                        + "failed_attempts, locked_until) VALUES (?, ?, ?, ?, ?, TRUE, 0, NULL)",
                username, hash, fullName, role, area);
        return byUsername(username).getId();
    }

    public void updateProfile(long id, String fullName) {
        jdbc.update("UPDATE app_user SET full_name = ? WHERE id = ?", fullName, id);
    }

    /** Đổi vai trò / tổ phụ trách; mật khẩu và trạng thái khóa giữ nguyên. */
    public void updateRole(long id, String role, String area) {
        jdbc.update("UPDATE app_user SET role = ?, area = ? WHERE id = ?", role, area, id);
    }

    public void setEnabled(long id, boolean enabled) {
        if (enabled) {
            jdbc.update("UPDATE app_user SET enabled = TRUE, failed_attempts = 0, locked_until = NULL WHERE id = ?", id);
        } else {
            jdbc.update("UPDATE app_user SET enabled = FALSE WHERE id = ?", id);
        }
    }

    /**
     * Đổi mật khẩu cá nhân (UC003). Trả null nếu thành công, ngược lại là thông báo lỗi
     * tương ứng luồng thay thế 6a/6b/6c của SRS.
     */
    @Transactional
    public String changePassword(long id, String currentPassword, String newPassword, String confirmPassword) {
        String hash = jdbc.queryForObject("SELECT password_hash FROM app_user WHERE id = ?", String.class, id);
        if (hash == null || !encoder.matches(currentPassword == null ? "" : currentPassword, hash)) {
            return "Mật khẩu hiện tại không chính xác.";
        }
        if (newPassword == null || !isStrong(newPassword)) {
            return "Mật khẩu mới phải có ít nhất 8 ký tự gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt.";
        }
        if (encoder.matches(newPassword, hash)) {
            return "Mật khẩu mới phải khác mật khẩu hiện tại.";
        }
        if (!newPassword.equals(confirmPassword)) {
            return "Xác nhận mật khẩu mới không trùng khớp.";
        }
        jdbc.update("UPDATE app_user SET password_hash = ? WHERE id = ?", encoder.encode(newPassword), id);
        return null;
    }

    /** 8-64 ký tự, có chữ hoa, chữ thường, chữ số và ký tự đặc biệt (UC003 - 6b). */
    public static boolean isStrong(String password) {
        if (password == null || password.length() < 8 || password.length() > 64) {
            return false;
        }
        boolean upper = false;
        boolean lower = false;
        boolean digit = false;
        boolean special = false;
        for (char c : password.toCharArray()) {
            if (Character.isUpperCase(c)) upper = true;
            else if (Character.isLowerCase(c)) lower = true;
            else if (Character.isDigit(c)) digit = true;
            else special = true;
        }
        return upper && lower && digit && special;
    }
}
