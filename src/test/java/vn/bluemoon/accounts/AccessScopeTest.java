package vn.bluemoon.accounts;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import vn.bluemoon.web.Access;
import vn.bluemoon.web.AccessService;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Kiểm thử phân quyền máy chủ: Tổ trưởng chỉ thấy dữ liệu tổ mình, Thủ quỹ chỉ đọc hộ/nhân khẩu. */
class AccessScopeTest {

    @Test
    @DisplayName("UC002: Quản trị viên BQL xem toàn bộ và được sửa hồ sơ hộ")
    void adminFullScope() {
        Access admin = new Access("bql_admin", "Nguyễn Văn A", "ADMIN", null);

        assertNull(admin.getScopeArea());
        assertTrue(admin.canEditPeople());
        assertTrue(admin.canManageAccounts());
        assertTrue(admin.canSee("Tổ dân phố số 9"));
    }

    @Test
    @DisplayName("UC002: Thủ quỹ tra cứu được mọi tổ nhưng không được thêm/sửa/xóa hộ")
    void cashierReadOnly() {
        Access cashier = new Access("thukuy_lan", "Nguyễn Thị Lan", "CASHIER", null);

        assertNull(cashier.getScopeArea());
        assertFalse(cashier.canEditPeople());
        assertFalse(cashier.canManageAccounts());
        assertTrue(cashier.canSee("Tổ dân phố số 2"));
        assertEquals("Thủ quỹ", cashier.getRoleLabel());
    }

    @Test
    @DisplayName("US-DN-06: Tổ trưởng chỉ thấy hộ đúng tổ được phân công")
    void leaderScopedToArea() {
        Access leader = new Access("totruong_to1", "Trần Văn Bình", "LEADER", "Tổ dân phố số 1");

        assertEquals("Tổ dân phố số 1", leader.getScopeArea());
        assertTrue(leader.canSee("Tổ dân phố số 1"));
        assertFalse(leader.canSee("Tổ dân phố số 2"));
        assertFalse(leader.canEditPeople());
    }

    @Test
    @DisplayName("US-DN-06: Tổ trưởng chưa được gán tổ thì không thấy dữ liệu nào")
    void leaderWithoutAreaSeesNothing() {
        Access leader = new Access("totruong_x", "Chưa phân tổ", "LEADER", null);

        assertEquals("\u0000", leader.getScopeArea());
        assertFalse(leader.canSee("Tổ dân phố số 1"));
    }

    @Test
    @DisplayName("UC002: nhãn vai trò dùng tiếng Việt thống nhất với SRS")
    void roleLabels() {
        assertEquals("Quản trị viên BQL", Access.roleLabel("ADMIN"));
        assertEquals("Thủ quỹ", Access.roleLabel("CASHIER"));
        assertEquals("Tổ trưởng dân phố", Access.roleLabel("LEADER"));
    }

    @Test
    @DisplayName("BUG-001: AccessService.enforceArea cưỡng bức Tổ trưởng về đúng tổ của mình")
    void enforceAreaOverridesLeaderQuery() {
        AccessService service = new AccessService(null);
        Access leader = new Access("lead_demo", "Tổ trưởng 1", "LEADER", "Tổ 1");
        Access admin = new Access("admin", "Quản trị", "ADMIN", null);
        Access unassignedLeader = new Access("lead_err", "Chưa gán", "LEADER", "");

        assertEquals("Tổ 1", service.enforceArea(leader, "Tổ 2"));
        assertEquals("Tổ 2", service.enforceArea(admin, "Tổ 2"));
        assertEquals("", service.enforceArea(admin, null));
        assertThrows(AccessDeniedException.class, () -> service.enforceArea(unassignedLeader, "Tổ 1"));
    }
}
