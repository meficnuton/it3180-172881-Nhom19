package vn.bluemoon;

import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.namedparam.*;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Service;
import vn.bluemoon.web.Access;
import vn.bluemoon.web.AccessService;

@Service
class ReportBook {
    record Grid(List<String> columns, List<List<String>> rows) {}

    final NamedParameterJdbcTemplate db;
    final AccessService accessService;

    ReportBook(NamedParameterJdbcTemplate db, AccessService accessService) {
        this.db = db;
        this.accessService = accessService;
    }

    Grid build(String view, Map<String, String> q, Authentication auth) {
        Access access = accessService.current(auth);
        String role = access.getRole();
        if ((Set.of("funds", "gifts", "population").contains(view) && role.equals("CASHIER"))
                || ((view.startsWith("cash") || Set.of("history", "debt").contains(view)) && role.equals("LEADER"))) {
            throw new AccessDeniedException("Sai quyền");
        }
        String area = accessService.enforceArea(access, q.get("area"));

        Map<String, Object> p = new HashMap<>();
        p.put("area", area);
        p.put("h", q.getOrDefault("h", ""));
        p.put("floor", q.getOrDefault("floor", ""));
        p.put("round", q.getOrDefault("round", ""));
        p.put("status", q.getOrDefault("status", ""));
        p.put("kind", q.getOrDefault("kind", ""));
        p.put("fee", q.getOrDefault("fee", ""));
        p.put("collector", q.getOrDefault("collector", ""));

        LocalDate day = date(q, "day", LocalDate.now());
        LocalDate from = date(q, "from", LocalDate.of(2000, 1, 1));
        LocalDate to = date(q, "to", LocalDate.of(2099, 12, 31));
        Ledger.need(!to.isBefore(from), "Khoảng ngày không hợp lệ.");
        p.put("day", day);
        p.put("from", from);
        p.put("to", to);

        String scope = " (:area='' or h.area=:area) and (:h='' or h.code=:h or h.apartment=:h or h.owner_name like concat('%',:h,'%')) and (:floor='' or h.floor_no=:floor) ";
        String join = " from obligation o join household h on h.id=o.household_id join collection_round c on c.id=o.round_id join fee f on f.id=c.fee_id ";
        String flt = " and (:round='' or c.id=:round) and (:kind='' or f.kind=:kind) and (:fee='' or f.id=:fee) ";
        String state = "case when f.kind='GIFT' and o.paid=0 then 'Không bắt buộc' when f.kind='GIFT' or o.paid>=o.due then 'Đã đóng' when o.paid=0 then 'Chưa đóng' else 'Đóng một phần' end";

        String sql = switch (view) {
            case "debt", "progress" ->
                    "select h.apartment `Căn hộ`,h.owner_name `Chủ hộ`,h.phone `Điện thoại`,c.name `Đợt thu`,o.due `Phải thu`,o.paid `Đã nộp`,greatest(o.due-o.paid,0) `Còn nợ`, "
                    + state + " `Trạng thái` " + join + " where " + scope + flt
                    + (view.equals("progress") ? " and c.closed=0 and c.starts<=:day " : "")
                    + " and (:status='' or (" + state + ")=:status) order by c.id,h.apartment";
            case "history" ->
                    "select h.apartment `Căn hộ`,r.id `Biên lai`,r.created_at `Ngày thu`,c.name `Đợt thu`,l.amount `Số tiền`,if(r.voided,'Đã hủy','Hợp lệ') `Trạng thái` "
                    + "from receipt_line l join receipt r on r.id=l.receipt_id join obligation o on o.id=l.obligation_id "
                    + "join household h on h.id=o.household_id join collection_round c on c.id=o.round_id join fee f on f.id=c.fee_id "
                    + "where " + scope + flt + " and r.created_at>=:from and r.created_at<date_add(:to,interval 1 day) order by r.id desc";
            case "funds" ->
                    "select f.name `Khoản thu`,sum(o.due) `Kế hoạch`,sum(o.paid) `Thực thu`,sum(greatest(o.due-o.paid,0)) `Còn nợ`,round(100*sum(o.paid)/nullif(sum(o.due),0),1) `Tỷ lệ (%)` "
                    + join + " where " + scope + flt + " and c.starts between :from and :to group by f.id,f.name order by f.name";
            case "gifts" ->
                    "select h.apartment `Căn hộ`,f.name `Quỹ`,sum(o.paid) `Đóng góp` "
                    + join + " where " + scope + flt + " and f.kind='GIFT' and c.starts between :from and :to group by h.apartment,f.name order by h.apartment,f.name";
            case "population" ->
                    "select h.area `Tổ`,h.floor_no `Tầng`,coalesce(p.gender,'Chưa rõ') `Giới tính`,p.registration_type `Đăng ký`,p.status `Cư trú`,"
                    + "case when p.birth_date is null then 'Chưa rõ' when timestampdiff(year,p.birth_date,:day)<6 then 'Dưới 6' when timestampdiff(year,p.birth_date,:day)<=22 then '6–22' when timestampdiff(year,p.birth_date,:day)<=60 then '23–60' else 'Trên 60' end `Nhóm tuổi`, count(*) `Số người` "
                    + "from resident p join household h on h.id=p.household_id where " + scope + " and (p.birth_date is null or p.birth_date<=:day) group by 1,2,3,4,5,6 order by 1,2";
            case "cash" ->
                    "select r.collector `Thủ quỹ`,if(r.method='BANK','Chuyển khoản','Tiền mặt') `Hình thức`,count(distinct if(r.voided,null,r.id)) `Số biên lai`,count(distinct if(r.voided,r.id,null)) `Đã hủy`,sum(if(r.voided,0,l.amount)) `Thực thu` "
                    + "from receipt r join receipt_line l on l.receipt_id=r.id where r.created_at>=:day and r.created_at<date_add(:day,interval 1 day) and (:collector='' or r.collector=:collector) group by r.collector,r.method";
            case "cashdetail" ->
                    "select r.id `Biên lai`,r.created_at `Ngày thu`,r.collector `Thủ quỹ`,r.method `Hình thức`,if(r.voided,'Đã hủy','Hợp lệ') `Trạng thái`,sum(l.amount) `Giá trị gốc` "
                    + "from receipt r join receipt_line l on l.receipt_id=r.id where r.created_at>=:day and r.created_at<date_add(:day,interval 1 day) and (:collector='' or r.collector=:collector) group by r.id order by r.id";
            default -> throw new IllegalArgumentException("Báo cáo không hợp lệ.");
        };

        Grid g = db.query(sql, p, rs -> {
            List<String> cols = new ArrayList<>();
            for (int i = 1; i <= rs.getMetaData().getColumnCount(); i++) {
                cols.add(rs.getMetaData().getColumnLabel(i));
            }
            List<List<String>> rows = new ArrayList<>();
            while (rs.next()) {
                List<String> row = new ArrayList<>();
                for (int i = 1; i <= cols.size(); i++) {
                    row.add(Objects.toString(rs.getString(i), ""));
                }
                rows.add(row);
            }
            return new Grid(cols, rows);
        });
        return view.equals("gifts") ? pivot(g) : g;
    }

    static LocalDate date(Map<String, String> q, String key, LocalDate def) {
        String s = q.get(key);
        try {
            return s == null || s.isBlank() ? def : LocalDate.parse(s);
        } catch (Exception e) {
            throw new IllegalArgumentException("Ngày không hợp lệ.");
        }
    }

    /** Xoay bảng đóng góp quỹ tự nguyện; luôn đặt dòng "Tổng cộng" ở cuối bảng (không trộn vào TreeMap). */
    static Grid pivot(Grid g) {
        List<String> funds = g.rows.stream().map(r -> r.get(1)).distinct().sorted().toList();
        List<String> cols = new ArrayList<>(List.of("Căn hộ"));
        cols.addAll(funds);
        Map<String, long[]> map = new TreeMap<>();
        long[] totals = new long[funds.size()];
        for (var r : g.rows) {
            int i = funds.indexOf(r.get(1));
            long n = Long.parseLong(r.get(2));
            map.computeIfAbsent(r.get(0), k -> new long[funds.size()])[i] += n;
            totals[i] += n;
        }
        List<List<String>> rows = new ArrayList<>();
        map.forEach((k, v) -> {
            List<String> row = new ArrayList<>(List.of(k));
            for (long n : v) {
                row.add(Long.toString(n));
            }
            rows.add(row);
        });
        if (!map.isEmpty()) {
            List<String> totalRow = new ArrayList<>(List.of("Tổng cộng"));
            for (long n : totals) {
                totalRow.add(Long.toString(n));
            }
            rows.add(totalRow);
        }
        return new Grid(cols, rows);
    }
}
