package vn.bluemoon.people;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.jdbc.support.KeyHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

/**
 * Truy cập dữ liệu hộ gia đình, nhân khẩu và biến động cư trú (UC005 - UC008).
 * Mọi truy vấn có tham số phạm vi tổ dân phố đều nhận scopeArea: null = toàn chung cư,
 * khác null = chỉ dữ liệu thuộc tổ đó (dùng cho tài khoản Tổ trưởng dân phố).
 */
@Service
public class PeopleService {

    public static final String STAYING = "Đang ở";
    public static final String TEMP_AWAY = "Tạm vắng";
    public static final String MOVED_OUT = "Đã chuyển đi";

    public static final String REG_PERMANENT = "Thường trú";
    public static final String REG_TEMPORARY = "Tạm trú";

    public static final String CHANGE_ADD = "Thêm nhân khẩu";
    public static final String CHANGE_TEMP_RESIDE = "Đăng ký tạm trú";
    public static final String CHANGE_TEMP_ABSENT = "Khai báo tạm vắng";
    public static final String CHANGE_MOVE_OUT = "Chuyển khẩu đi";
    public static final String CHANGE_OWNER = "Đổi chủ hộ";

    public static final List<String> STATUSES = List.of(STAYING, TEMP_AWAY, MOVED_OUT);
    public static final List<String> GENDERS = List.of("Nam", "Nữ");
    public static final List<String> REGISTRATIONS = List.of(REG_PERMANENT, REG_TEMPORARY);
    public static final List<String> CHANGE_TYPES =
            List.of(CHANGE_ADD, CHANGE_TEMP_RESIDE, CHANGE_TEMP_ABSENT, CHANGE_MOVE_OUT, CHANGE_OWNER);

    private final JdbcTemplate jdbc;

    public PeopleService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    private static final RowMapper<Household> HOUSEHOLD = (rs, i) -> {
        Household h = new Household();
        h.setId(rs.getLong("id"));
        h.setCode(rs.getString("code"));
        h.setApartment(rs.getString("apartment"));
        h.setOwnerName(rs.getString("owner_name"));
        h.setAreaSqm(rs.getBigDecimal("area_sqm"));
        h.setArea(rs.getString("area"));
        int floor = rs.getInt("floor_no");
        h.setFloorNo(rs.wasNull() ? null : floor);
        h.setPhone(rs.getString("phone"));
        h.setActive(rs.getBoolean("active"));
        h.setStayingCount(rs.getLong("staying"));
        return h;
    };

    private static final RowMapper<Resident> RESIDENT = (rs, i) -> {
        Resident r = new Resident();
        r.setId(rs.getLong("id"));
        r.setHouseholdId(rs.getLong("household_id"));
        r.setFullName(rs.getString("full_name"));
        r.setIdentityNo(rs.getString("identity_no"));
        Date birth = rs.getDate("birth_date");
        r.setBirthDate(birth == null ? null : birth.toLocalDate());
        r.setPhone(rs.getString("phone"));
        r.setStatus(rs.getString("status"));
        r.setGender(rs.getString("gender"));
        r.setRegistrationType(rs.getString("registration_type"));
        r.setHouseholdCode(rs.getString("household_code"));
        r.setApartment(rs.getString("apartment"));
        r.setArea(rs.getString("area"));
        return r;
    };

    private static final RowMapper<ChangeEntry> CHANGE = (rs, i) -> {
        ChangeEntry c = new ChangeEntry();
        c.setId(rs.getLong("id"));
        c.setResidentId(rs.getLong("resident_id"));
        c.setResidentName(rs.getString("full_name"));
        c.setIdentityNo(rs.getString("identity_no"));
        c.setChangeType(rs.getString("change_type"));
        Date on = rs.getDate("changed_on");
        c.setChangedOn(on == null ? null : on.toLocalDate());
        c.setNote(rs.getString("note"));
        java.sql.Date until=rs.getDate("until_date");
        c.setUntilDate(until==null?null:until.toLocalDate());
        c.setHouseholdId(rs.getLong("household_id"));
        c.setHouseholdCode(rs.getString("household_code"));
        c.setApartment(rs.getString("apartment"));
        return c;
    };

    // ------------------------------------------------------------------ danh mục tổ

    /** Danh mục tổ dân phố lấy từ dữ liệu hộ đang có, dùng cho ô chọn và bộ lọc. */
    public List<String> areas() {
        return jdbc.queryForList(
                "SELECT DISTINCT area FROM household WHERE area IS NOT NULL AND area <> '' ORDER BY area",
                String.class);
    }

    public List<Integer> floors() {
        return jdbc.queryForList(
                "SELECT DISTINCT floor_no FROM household WHERE floor_no IS NOT NULL ORDER BY floor_no",
                Integer.class);
    }

    // ------------------------------------------------------------------ hộ gia đình

    public List<Household> households(String keyword, Integer floorNo, String area, String state) {
        StringBuilder sql = new StringBuilder(
                "SELECT h.*, (SELECT COUNT(*) FROM resident r WHERE r.household_id = h.id AND r.status = ?) AS staying "
                        + "FROM household h WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        args.add(STAYING);
        if (area != null && !area.isBlank()) {
            sql.append(" AND h.area = ?");
            args.add(area);
        }
        if (floorNo != null) {
            sql.append(" AND h.floor_no = ?");
            args.add(floorNo);
        }
        if ("active".equals(state)) {
            sql.append(" AND h.active = TRUE");
        } else if ("left".equals(state)) {
            sql.append(" AND h.active = FALSE");
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (h.code LIKE ? OR h.apartment LIKE ? OR h.owner_name LIKE ? OR h.phone LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY h.apartment");
        return jdbc.query(sql.toString(), HOUSEHOLD, args.toArray());
    }

    public Household household(long id) {
        List<Household> rows = jdbc.query(
                "SELECT h.*, (SELECT COUNT(*) FROM resident r WHERE r.household_id = h.id AND r.status = ?) AS staying "
                        + "FROM household h WHERE h.id = ?",
                HOUSEHOLD, STAYING, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    /** Tra hộ theo mã hộ chính xác, dùng khi nhập Excel cần gắn nhân khẩu vào hộ. */
    public Household householdByCode(String code) {
        List<Household> rows = jdbc.query(
                "SELECT h.*, (SELECT COUNT(*) FROM resident r WHERE r.household_id = h.id AND r.status = ?) AS staying "
                        + "FROM household h WHERE h.code = ?",
                HOUSEHOLD, STAYING, code);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean codeTaken(String code, Long excludeId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM household WHERE code = ? AND (? IS NULL OR id <> ?)",
                Integer.class, code, excludeId, excludeId);
        return count != null && count > 0;
    }

    /** Chặn hai hộ đang cư trú cùng một căn hộ; hộ đã chuyển đi không tính. */
    public boolean apartmentTaken(String apartment, Long excludeId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM household WHERE apartment = ? AND active = TRUE AND (? IS NULL OR id <> ?)",
                Integer.class, apartment, excludeId, excludeId);
        return count != null && count > 0;
    }

    public long insertHousehold(Household h) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO household(code, apartment, owner_name, area_sqm, area, active, floor_no, phone) "
                            + "VALUES (?, ?, ?, ?, ?, TRUE, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setString(1, h.getCode());
            ps.setString(2, h.getApartment());
            ps.setString(3, h.getOwnerName());
            ps.setBigDecimal(4, h.getAreaSqm());
            ps.setString(5, h.getArea());
            if (h.getFloorNo() == null) {
                ps.setNull(6, java.sql.Types.INTEGER);
            } else {
                ps.setInt(6, h.getFloorNo());
            }
            ps.setString(7, h.getPhone());
            return ps;
        }, keys);
        Number key = keys.getKey();
        return key == null ? 0L : key.longValue();
    }

    public void updateHousehold(Household h) {
        jdbc.update("UPDATE household SET code = ?, apartment = ?, owner_name = ?, area_sqm = ?, area = ?, "
                        + "floor_no = ?, phone = ? WHERE id = ?",
                h.getCode(), h.getApartment(), h.getOwnerName(), h.getAreaSqm(), h.getArea(),
                h.getFloorNo(), h.getPhone(), h.getId());
    }

    /** Hủy logic: giữ bản ghi và lịch sử biên lai, chỉ đánh dấu ngừng cư trú. */
    public void deactivateHousehold(long id) {
        jdbc.update("UPDATE household SET active = FALSE WHERE id = ?", id);
    }

    /** Số khoản phải thu còn thiếu của hộ, dùng để cảnh báo khi hủy hộ (UC005 - 3b). */
    public BigDecimal outstanding(long householdId) {
        BigDecimal total = jdbc.queryForObject(
                "SELECT COALESCE(SUM(due - paid), 0) FROM obligation WHERE household_id = ? AND due > paid",
                BigDecimal.class, householdId);
        return total == null ? BigDecimal.ZERO : total;
    }

    // ------------------------------------------------------------------ nhân khẩu

    public List<Resident> residentsOf(long householdId) {
        return jdbc.query(
                "SELECT r.*, h.code AS household_code, h.apartment, h.area FROM resident r "
                        + "JOIN household h ON h.id = r.household_id WHERE r.household_id = ? "
                        + "ORDER BY CASE r.status WHEN '" + STAYING + "' THEN 0 WHEN '" + TEMP_AWAY + "' THEN 1 ELSE 2 END,"
                        + " r.full_name",
                RESIDENT, householdId);
    }

    public Resident resident(long id) {
        List<Resident> rows = jdbc.query(
                "SELECT r.*, h.code AS household_code, h.apartment, h.area FROM resident r "
                        + "JOIN household h ON h.id = r.household_id WHERE r.id = ?",
                RESIDENT, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public boolean identityTaken(String identityNo, Long excludeId) {
        if (identityNo == null || identityNo.isBlank()) {
            return false;
        }
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM resident WHERE identity_no = ? AND (? IS NULL OR id <> ?)",
                Integer.class, identityNo, excludeId, excludeId);
        return count != null && count > 0;
    }

    public long insertResident(Resident r) {
        KeyHolder keys = new GeneratedKeyHolder();
        jdbc.update(connection -> {
            PreparedStatement ps = connection.prepareStatement(
                    "INSERT INTO resident(household_id, full_name, identity_no, birth_date, phone, status, gender, "
                            + "registration_type) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
                    Statement.RETURN_GENERATED_KEYS);
            ps.setLong(1, r.getHouseholdId());
            ps.setString(2, r.getFullName());
            ps.setString(3, r.getIdentityNo());
            ps.setDate(4, r.getBirthDate() == null ? null : Date.valueOf(r.getBirthDate()));
            ps.setString(5, r.getPhone());
            ps.setString(6, r.getStatus());
            ps.setString(7, r.getGender());
            ps.setString(8, r.getRegistrationType());
            return ps;
        }, keys);
        Number key = keys.getKey();
        return key == null ? 0L : key.longValue();
    }

    public void updateResident(Resident r) {
        jdbc.update("UPDATE resident SET full_name = ?, identity_no = ?, birth_date = ?, phone = ?, status = ?, "
                        + "gender = ?, registration_type = ? WHERE id = ?",
                r.getFullName(), r.getIdentityNo(),
                r.getBirthDate() == null ? null : Date.valueOf(r.getBirthDate()),
                r.getPhone(), r.getStatus(), r.getGender(), r.getRegistrationType(), r.getId());
    }

    public void setStatus(long residentId, String status, String registrationType) {
        jdbc.update("UPDATE resident SET status = ?, registration_type = COALESCE(?, registration_type) WHERE id = ?",
                status, registrationType, residentId);
    }

    @Transactional
    public void deleteResident(long residentId) {
        jdbc.update("DELETE FROM residence_change WHERE resident_id = ? AND change_type = ?",
                residentId, CHANGE_ADD);
        jdbc.update("DELETE FROM resident WHERE id = ?", residentId);
    }

    public boolean hasChanges(long residentId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM residence_change WHERE resident_id = ?", Integer.class, residentId);
        return count != null && count > 0;
    }

    /**
     * Cho phép xóa cứng nhân khẩu nhập nhầm nếu mới chỉ có duy nhất mốc khởi tạo ban đầu (CHANGE_ADD);
     * chặn xóa cứng khi đã phát sinh thêm biến động cư trú khác để bảo toàn lịch sử.
     */
    public boolean hasSubstantiveChanges(long residentId) {
        Integer total = jdbc.queryForObject(
                "SELECT COUNT(*) FROM residence_change WHERE resident_id = ?", Integer.class, residentId);
        if (total == null || total == 0) {
            return false;
        }
        if (total > 1) {
            return true;
        }
        Integer nonInitial = jdbc.queryForObject(
                "SELECT COUNT(*) FROM residence_change WHERE resident_id = ? AND change_type <> ?",
                Integer.class, residentId, CHANGE_ADD);
        return nonInitial != null && nonInitial > 0;
    }

    public long countStaying(long householdId) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM resident WHERE household_id = ? AND status = ?",
                Integer.class, householdId, STAYING);
        return count == null ? 0 : count;
    }

    // ------------------------------------------------------------------ tìm kiếm

    /** Tìm nhân khẩu theo họ tên / CCCD / SĐT / số căn hộ / mã hộ, có lọc trạng thái và phạm vi tổ. */
    public List<Resident> searchResidents(String keyword, String status, String scopeArea) {
        StringBuilder sql = new StringBuilder(
                "SELECT r.*, h.code AS household_code, h.apartment, h.area FROM resident r "
                        + "JOIN household h ON h.id = r.household_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (scopeArea != null) {
            sql.append(" AND h.area = ?");
            args.add(scopeArea);
        }
        if (status != null && !status.isBlank()) {
            sql.append(" AND r.status = ?");
            args.add(status);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (r.full_name LIKE ? OR r.identity_no LIKE ? OR r.phone LIKE ? "
                    + "OR h.apartment LIKE ? OR h.code LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            for (int i = 0; i < 5; i++) {
                args.add(like);
            }
        }
        sql.append(" ORDER BY h.apartment, r.full_name");
        return jdbc.query(sql.toString(), RESIDENT, args.toArray());
    }

    // ------------------------------------------------------------------ biến động

    public List<ChangeEntry> changesOfHousehold(long householdId) {
        return jdbc.query(
                "SELECT c.*, r.full_name, r.identity_no, h.id AS household_id, "
                        + "h.code AS household_code, h.apartment "
                        + "FROM residence_change c JOIN resident r ON r.id = c.resident_id "
                        + "JOIN household h ON h.id = r.household_id WHERE r.household_id = ? "
                        + "ORDER BY c.changed_on DESC, c.id DESC",
                CHANGE, householdId);
    }

    /** Dòng thời gian toàn chung cư (hoặc trong tổ), lọc theo loại biến động và từ khóa. */
    public List<ChangeEntry> changes(String type, String keyword, String scopeArea, int limit) {
        StringBuilder sql = new StringBuilder(
                "SELECT c.*, r.full_name, r.identity_no, h.id AS household_id, "
                        + "h.code AS household_code, h.apartment "
                        + "FROM residence_change c JOIN resident r ON r.id = c.resident_id "
                        + "JOIN household h ON h.id = r.household_id WHERE 1 = 1");
        List<Object> args = new ArrayList<>();
        if (scopeArea != null) {
            sql.append(" AND h.area = ?");
            args.add(scopeArea);
        }
        if (type != null && !type.isBlank()) {
            sql.append(" AND c.change_type = ?");
            args.add(type);
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (r.full_name LIKE ? OR h.apartment LIKE ? OR h.code LIKE ?)");
            String like = "%" + keyword.trim() + "%";
            args.add(like);
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY c.changed_on DESC, c.id DESC LIMIT ").append(Math.max(1, limit));
        return jdbc.query(sql.toString(), CHANGE, args.toArray());
    }

    public void insertChange(long residentId, String type, LocalDate changedOn, String note) {
        jdbc.update("INSERT INTO residence_change(resident_id, change_type, changed_on, note) VALUES (?, ?, ?, ?)",
                residentId, type, Date.valueOf(changedOn), note);
    }

    /**
     * Ghi nhận biến động và đồng bộ trạng thái cư trú của nhân khẩu trong cùng giao dịch
     * (UC007 - bước 6). Trả về mô tả trạng thái đã áp dụng để hiển thị lại cho người dùng.
     */
    @Transactional
    public void recordChange(Resident resident, String type, LocalDate changedOn, String note) {
        recordChange(resident,type,changedOn,note,null);
    }

    @Transactional
    public void recordChange(Resident resident,String type,LocalDate changedOn,String note,LocalDate until){
        if(until==null) insertChange(resident.getId(), type, changedOn, note);
        else jdbc.update("INSERT INTO residence_change(resident_id,change_type,changed_on,note,until_date) VALUES(?,?,?,?,?)",resident.getId(),type,changedOn,note,until);
        switch (type) {
            case CHANGE_TEMP_RESIDE -> setStatus(resident.getId(), STAYING, REG_TEMPORARY);
            case CHANGE_TEMP_ABSENT -> setStatus(resident.getId(), TEMP_AWAY, null);
            case CHANGE_MOVE_OUT -> setStatus(resident.getId(), MOVED_OUT, null);
            case CHANGE_ADD -> setStatus(resident.getId(), STAYING, null);
            case CHANGE_OWNER -> jdbc.update(
                    "UPDATE household SET owner_name = ? WHERE id = ?",
                    resident.getFullName(), resident.getHouseholdId());
            default -> {
                // loại biến động khác: chỉ ghi nhật ký, không đổi trạng thái
            }
        }
    }
}
