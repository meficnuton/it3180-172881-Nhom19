package vn.bluemoon.people;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;

import java.util.ArrayList;
import java.util.List;

/**
 * JdbcTemplate giả: ghi lại câu SQL và tham số, trả về giá trị đặt trước.
 * Chỉ dùng cho kiểm thử luồng nghiệp vụ, không thay thế kiểm thử tích hợp với MySQL.
 */
class FakeJdbc extends JdbcTemplate {

    final List<String> sqls = new ArrayList<>();
    final List<Object[]> argsList = new ArrayList<>();
    Integer count = 0;
    Object scalar;
    int queryCount;

    String lastSql() {
        return sqls.get(sqls.size() - 1);
    }

    Object[] lastArgs() {
        return argsList.get(argsList.size() - 1);
    }

    private void record(String sql, Object... args) {
        sqls.add(sql.replaceAll("\\s+", " ").trim());
        argsList.add(args);
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> List<T> query(String sql, RowMapper<T> mapper, Object... args) {
        record(sql, args);
        queryCount++;
        return new ArrayList<>();
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T queryForObject(String sql, Class<T> type, Object... args) {
        record(sql, args);
        Object value = scalar != null ? scalar : count;
        if (type == Integer.class) {
            return (T) Integer.valueOf(value == null ? 0 : ((Number) value).intValue());
        }
        if (type == Long.class) {
            return (T) Long.valueOf(value == null ? 0 : ((Number) value).longValue());
        }
        if (type == String.class) {
            return (T) (value == null ? null : value.toString());
        }
        return (T) value;
    }

    @Override
    public int update(String sql, Object... args) {
        record(sql, args);
        return 1;
    }

    /** Nhánh insert có lấy khóa tự tăng (hộ, nhân khẩu). */
    @Override
    public int update(org.springframework.jdbc.core.PreparedStatementCreator creator,
                      org.springframework.jdbc.support.KeyHolder keyHolder) {
        record("INSERT");
        return 1;
    }

    @Override
    public <T> List<T> queryForList(String sql, Class<T> type, Object... args) {
        record(sql, args);
        queryCount++;
        return new ArrayList<>();
    }
}
