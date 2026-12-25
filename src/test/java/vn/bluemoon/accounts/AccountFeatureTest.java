package vn.bluemoon.accounts;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Kiểm thử theo tính năng cho UC003 (mật khẩu — gọi trực tiếp AccountService) và UC004 (trạng thái, nhãn vai trò). */
class AccountFeatureTest {

    private static final class PasswordStubJdbc extends JdbcTemplate {
        private final String storedHash;
        String updatedHash;
        int updateCalls;

        PasswordStubJdbc(String storedHash) {
            this.storedHash = storedHash;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
            if (requiredType == String.class) {
                return (T) storedHash;
            }
            return null;
        }

        @Override
        public int update(String sql, Object... args) {
            updateCalls++;
            if (args != null && args.length > 0 && args[0] instanceof String s) {
                updatedHash = s;
            }
            return 1;
        }
    }

    @Test
    @DisplayName("UC003: mật khẩu mới phải đủ 4 nhóm ký tự và tối thiểu 8 ký tự")
    void uc003_passwordPolicy() {
        assertTrue(AccountService.isStrong("ThuQuy#2026!"));
        assertFalse(AccountService.isStrong("thuquy2026"), "thiếu chữ hoa và ký tự đặc biệt");
        assertFalse(AccountService.isStrong("THUQUY#2026"), "thiếu chữ thường");
        assertFalse(AccountService.isStrong("ThuQuy#"), "ngắn hơn 8 ký tự");
        assertFalse(AccountService.isStrong(null));
    }

    @Test
    @DisplayName("UC003: chuỗi băm BCrypt khớp mật khẩu gốc và không lộ văn bản rõ")
    void uc003_bcryptRoundTrip() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        String hash = encoder.encode("BlueMoon@2026");

        assertTrue(encoder.matches("BlueMoon@2026", hash));
        assertFalse(encoder.matches("BlueMoon@2027", hash));
        assertFalse(hash.contains("BlueMoon"));
    }

    @Test
    @DisplayName("UC004: nhãn vai trò và phạm vi tổ hiển thị đúng tiếng Việt")
    void uc004_roleLabels() {
        AccountService.Account admin = new AccountService.Account();
        admin.setRole("ADMIN");
        assertEquals("Quản trị viên BQL", admin.getScopeLabel());

        AccountService.Account leader = new AccountService.Account();
        leader.setRole("LEADER");
        leader.setArea("Tổ dân phố số 2");
        assertEquals("Tổ trưởng dân phố (Tổ dân phố số 2)", leader.getScopeLabel());
    }

    @Test
    @DisplayName("UC004: tài khoản bị khóa hiển thị 'Đã khóa', khóa tạm hiển thị 'Đang khóa tạm'")
    void uc004_stateLabels() {
        AccountService.Account a = new AccountService.Account();
        a.setEnabled(false);
        assertEquals("Đã khóa", a.getStateLabel());

        AccountService.Account temp = new AccountService.Account();
        temp.setEnabled(true);
        temp.setLockedUntil(LocalDateTime.now().plusMinutes(10));
        assertTrue(temp.isTempLocked());
        assertEquals("Đang khóa tạm", temp.getStateLabel());

        AccountService.Account ok = new AccountService.Account();
        ok.setEnabled(true);
        ok.setLockedUntil(LocalDateTime.now().minusMinutes(1));
        assertEquals("Đang hoạt động", ok.getStateLabel());
    }

    @Test
    @DisplayName("UC003: gọi AccountService.changePassword từ chối mật khẩu hiện tại sai")
    void uc003_wrongCurrentPasswordRejected() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        PasswordStubJdbc jdbc = new PasswordStubJdbc(encoder.encode("BlueMoon@2026"));
        AccountService service = new AccountService(jdbc, encoder);

        String error = service.changePassword(1L, "SaiMatKhau#1", "MoiMatKhau#2026", "MoiMatKhau#2026");

        assertEquals("Mật khẩu hiện tại không chính xác.", error);
        assertEquals(0, jdbc.updateCalls);
    }

    @Test
    @DisplayName("UC003: gọi AccountService.changePassword từ chối mật khẩu mới yếu")
    void uc003_weakNewPasswordRejected() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        PasswordStubJdbc jdbc = new PasswordStubJdbc(encoder.encode("BlueMoon@2026"));
        AccountService service = new AccountService(jdbc, encoder);

        String error = service.changePassword(1L, "BlueMoon@2026", "12345678", "12345678");

        assertEquals("Mật khẩu mới phải có ít nhất 8 ký tự gồm chữ hoa, chữ thường, chữ số và ký tự đặc biệt.", error);
        assertEquals(0, jdbc.updateCalls);
    }

    @Test
    @DisplayName("UC003: gọi AccountService.changePassword từ chối xác nhận không khớp")
    void uc003_confirmationMismatchRejected() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        PasswordStubJdbc jdbc = new PasswordStubJdbc(encoder.encode("BlueMoon@2026"));
        AccountService service = new AccountService(jdbc, encoder);

        String error = service.changePassword(1L, "BlueMoon@2026", "MoiMatKhau#2026", "KhacMatKhau#2026");

        assertEquals("Xác nhận mật khẩu mới không trùng khớp.", error);
        assertEquals(0, jdbc.updateCalls);
    }

    @Test
    @DisplayName("UC003: gọi AccountService.changePassword từ chối mật khẩu mới trùng mật khẩu cũ")
    void uc003_samePasswordRejected() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        PasswordStubJdbc jdbc = new PasswordStubJdbc(encoder.encode("BlueMoon@2026"));
        AccountService service = new AccountService(jdbc, encoder);

        String error = service.changePassword(1L, "BlueMoon@2026", "BlueMoon@2026", "BlueMoon@2026");

        assertEquals("Mật khẩu mới phải khác mật khẩu hiện tại.", error);
        assertEquals(0, jdbc.updateCalls);
    }

    @Test
    @DisplayName("UC003: gọi AccountService.changePassword hợp lệ thì băm BCrypt và lưu CSDL")
    void uc003_validChangeAccepts() {
        BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();
        PasswordStubJdbc jdbc = new PasswordStubJdbc(encoder.encode("BlueMoon@2026"));
        AccountService service = new AccountService(jdbc, encoder);

        String error = service.changePassword(1L, "BlueMoon@2026", "ThuQuy#2026!", "ThuQuy#2026!");

        assertNull(error);
        assertEquals(1, jdbc.updateCalls);
        assertNotNull(jdbc.updatedHash);
        assertTrue(encoder.matches("ThuQuy#2026!", jdbc.updatedHash));
    }
}
