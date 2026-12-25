package vn.bluemoon.web;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Đọc vai trò và tổ dân phố của tài khoản đang đăng nhập từ bảng app_user.
 * Mọi controller của module đều gọi lớp này trước khi xử lý để kiểm tra quyền ở máy chủ
 * (không dựa vào việc ẩn nút trên giao diện).
 */
@Component
public class AccessService {

    private final JdbcTemplate jdbc;

    public AccessService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Access current(Authentication authentication) {
        if (authentication == null || !authentication.isAuthenticated()) {
            throw new AccessDeniedException("Chưa đăng nhập");
        }
        String username = authentication.getName();
        if (username == null || username.isBlank() || "anonymousUser".equals(username)) {
            throw new AccessDeniedException("Chưa đăng nhập");
        }
        List<Object[]> rows = jdbc.query(
                "SELECT username, full_name, role, area, enabled, locked_until FROM app_user WHERE username = ?",
                (rs, i) -> new Object[]{
                        rs.getString("username"),
                        rs.getString("full_name"),
                        rs.getString("role"),
                        rs.getString("area"),
                        rs.getBoolean("enabled"),
                        rs.getTimestamp("locked_until")
                },
                username);
        if (rows.isEmpty()) {
            throw new AccessDeniedException("Tài khoản không tồn tại trong hệ thống");
        }
        Object[] row = rows.get(0);
        if (!Boolean.TRUE.equals(row[4])) {
            throw new AccessDeniedException("Tài khoản đã bị khóa hoặc đã hủy");
        }
        Timestamp lockedUntil = (Timestamp) row[5];
        if (lockedUntil != null && lockedUntil.toLocalDateTime().isAfter(LocalDateTime.now())) {
            throw new AccessDeniedException("Tài khoản đang bị khóa tạm thời");
        }
        return new Access((String) row[0], (String) row[1], (String) row[2], (String) row[3]);
    }

    /**
     * Cưỡng bức phạm vi tổ dân phố ở phía máy chủ (BUG-001 / NFR-04).
     * Tổ trưởng luôn bị ghi đè về đúng tổ của mình (ném 403 nếu chưa gán tổ);
     * Quản trị viên và Thủ quỹ giữ nguyên tham số lọc người dùng chọn.
     */
    public String enforceArea(Access access, String requestedArea) {
        if (access == null) {
            throw new AccessDeniedException("Chưa đăng nhập");
        }
        if (access.isLeader()) {
            String assigned = access.getArea();
            if (assigned == null || assigned.isBlank()) {
                throw new AccessDeniedException("Chưa gán tổ");
            }
            return assigned;
        }
        return requestedArea == null ? "" : requestedArea.trim();
    }
}
