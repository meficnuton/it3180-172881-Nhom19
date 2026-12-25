package vn.bluemoon.people;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kiểm thử theo tính năng cho UC005 - UC007 (hộ, nhân khẩu, biến động).
 * HttpClient giả lập trả kết quả theo đúng câu SQL mà PeopleService phát ra,
 * nhờ vậy kiểm tra được luồng gọi và tham số mà không cần MySQL.
 */
class PeopleFeatureTest {

    // ---------------------------------------------------------------- UC005: hủy logic hộ

    @Test
    @DisplayName("UC005: hủy hộ chỉ chuyển active=FALSE, không xóa bản ghi")
    void uc005_softDeleteHousehold() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);

        service.deactivateHousehold(7L);

        assertEquals("UPDATE household SET active = FALSE WHERE id = ?", db.lastSql());
        assertEquals(7L, db.lastArgs()[0]);
    }

    @Test
    @DisplayName("UC005: cảnh báo công nợ lấy từ tổng due - paid còn thiếu")
    void uc005_outstandingDebt() {
        FakeJdbc db = new FakeJdbc();
        db.scalar = new BigDecimal("328500");
        PeopleService service = new PeopleService(db);

        BigDecimal debt = service.outstanding(12L);

        assertTrue(db.lastSql().contains("SUM(due - paid)"));
        assertEquals(new BigDecimal("328500"), debt);
    }

    @Test
    @DisplayName("UC005: công nợ rỗng được quy về 0 đồng, không trả null ra giao diện")
    void uc005_outstandingNullBecomesZero() {
        FakeJdbc db = new FakeJdbc();
        db.scalar = null;
        db.count = null;
        PeopleService service = new PeopleService(db);

        assertEquals(BigDecimal.ZERO, service.outstanding(12L));
    }

    @Test
    @DisplayName("UC005: kiểm tra trùng số căn hộ bỏ qua chính hộ đang sửa")
    void uc005_apartmentTakenExcludesSelf() {
        FakeJdbc db = new FakeJdbc();
        db.count = 0;
        PeopleService service = new PeopleService(db);

        assertFalse(service.apartmentTaken("P1205", 5L));
        assertTrue(db.lastSql().contains("(? IS NULL OR id <> ?)"));
        assertEquals(5L, db.lastArgs()[1]);
    }

    // ---------------------------------------------------------------- UC006: nhân khẩu

    @Test
    @DisplayName("UC006: số nhân khẩu đang ở chỉ đếm trạng thái 'Đang ở'")
    void uc006_countsOnlyStaying() {
        FakeJdbc db = new FakeJdbc();
        db.count = 3;
        PeopleService service = new PeopleService(db);

        assertEquals(3L, service.countStaying(9L));
        assertEquals("Đang ở", db.lastArgs()[1]);
    }

    @Test
    @DisplayName("UC006: CCCD để trống không bị coi là trùng")
    void uc006_blankIdentityNeverDuplicated() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);

        assertFalse(service.identityTaken(null, null));
        assertFalse(service.identityTaken("  ", null));
        assertEquals(0, db.queryCount);
    }

    @Test
    @DisplayName("UC006: CCCD đã có ở nhân khẩu khác bị phát hiện")
    void uc006_identityDuplicateDetected() {
        FakeJdbc db = new FakeJdbc();
        db.count = 1;
        PeopleService service = new PeopleService(db);

        assertTrue(service.identityTaken("001192012345", 4L));
        assertEquals("001192012345", db.lastArgs()[0]);
    }

    // ---------------------------------------------------------------- UC007: biến động

    @Test
    @DisplayName("UC007: khai báo tạm vắng ghi biến động và đổi trạng thái sang 'Tạm vắng'")
    void uc007_tempAbsentUpdatesStatus() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);
        Resident r = new Resident();
        r.setId(21L);
        r.setHouseholdId(3L);
        r.setFullName("Phạm Minh Khoa");

        service.recordChange(r, PeopleService.CHANGE_TEMP_ABSENT, LocalDate.of(2026, 11, 1), "Công tác Đà Nẵng");

        assertTrue(db.sqls.get(0).startsWith("INSERT INTO residence_change"));
        assertTrue(db.sqls.get(1).startsWith("UPDATE resident SET status = ?"));
        assertEquals("Tạm vắng", db.argsList.get(1)[0]);
        assertEquals(21L, db.argsList.get(1)[2]);
    }

    @Test
    @DisplayName("UC007: đăng ký tạm trú đặt trạng thái 'Đang ở' và loại cư trú 'Tạm trú'")
    void uc007_tempResidenceKeepsCounting() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);
        Resident r = new Resident();
        r.setId(22L);
        r.setHouseholdId(3L);

        service.recordChange(r, PeopleService.CHANGE_TEMP_RESIDE, LocalDate.of(2026, 11, 2), null);

        assertEquals("Đang ở", db.argsList.get(1)[0]);
        assertEquals("Tạm trú", db.argsList.get(1)[1]);
    }

    @Test
    @DisplayName("UC007: đổi chủ hộ cập nhật luôn household.owner_name")
    void uc007_ownerChangeSyncsHousehold() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);
        Resident r = new Resident();
        r.setId(23L);
        r.setHouseholdId(4L);
        r.setFullName("Trần Văn Bình");

        service.recordChange(r, PeopleService.CHANGE_OWNER, LocalDate.of(2026, 11, 3), "Biên bản họp hộ");

        assertEquals("UPDATE household SET owner_name = ? WHERE id = ?", db.lastSql());
        assertEquals("Trần Văn Bình", db.lastArgs()[0]);
        assertEquals(4L, db.lastArgs()[1]);
    }

    @Test
    @DisplayName("UC007: chuyển khẩu đi chuyển trạng thái 'Đã chuyển đi' và giữ lịch sử")
    void uc007_moveOutKeepsHistory() {
        FakeJdbc db = new FakeJdbc();
        db.count = 2;
        PeopleService service = new PeopleService(db);
        Resident r = new Resident();
        r.setId(24L);
        r.setHouseholdId(5L);

        service.recordChange(r, PeopleService.CHANGE_MOVE_OUT, LocalDate.of(2026, 11, 4), "Chuyển sang tỉnh khác");

        assertEquals("Đã chuyển đi", db.argsList.get(1)[0]);
        assertTrue(service.hasChanges(24L));
    }

    @Test
    @DisplayName("UC007: bản ghi biến động lưu ngày phát sinh dạng DATE")
    void uc007_changeDateIsSqlDate() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);

        service.insertChange(24L, PeopleService.CHANGE_TEMP_ABSENT, LocalDate.of(2026, 11, 5), "ghi chú");

        java.sql.Date stored = (java.sql.Date) db.lastArgs()[2];
        assertEquals("2026-11-05", stored.toString());
    }

    @Test
    @DisplayName("UC006: danh mục trạng thái, giới tính và loại cư trú đúng quy ước tiếng Việt")
    void uc006_referenceValues() {
        assertEquals(java.util.List.of("Đang ở", "Tạm vắng", "Đã chuyển đi"), PeopleService.STATUSES);
        assertEquals(java.util.List.of("Nam", "Nữ"), PeopleService.GENDERS);
        assertEquals(java.util.List.of("Thường trú", "Tạm trú"), PeopleService.REGISTRATIONS);
        assertNull(new Resident().getStatus());
    }

    @Test
    @DisplayName("UC006: xóa nhân khẩu xóa bản ghi khởi tạo CHANGE_ADD trước khi xóa resident")
    void uc006_deleteResidentRemovesInitialChangeFirst() {
        FakeJdbc db = new FakeJdbc();
        PeopleService service = new PeopleService(db);

        service.deleteResident(99L);

        assertEquals(2, db.sqls.size());
        assertTrue(db.sqls.get(0).startsWith("DELETE FROM residence_change"));
        assertEquals("DELETE FROM resident WHERE id = ?", db.sqls.get(1));
        assertEquals(99L, db.lastArgs()[0]);
    }
}
