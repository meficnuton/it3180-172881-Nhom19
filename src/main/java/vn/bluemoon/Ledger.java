package vn.bluemoon;

import java.math.*;
import java.time.*;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class Ledger {
    final JdbcTemplate db;

    public Ledger(JdbcTemplate db) {
        this.db = db;
    }

    static void need(boolean ok, String why) {
        if (!ok) {
            throw new IllegalArgumentException(why);
        }
    }

    long id() {
        return db.queryForObject("select last_insert_id()", Long.class);
    }

    static String text(String s, int max) {
        need(s != null && !s.isBlank() && s.length() <= max, "Nội dung trống hoặc vượt độ dài cho phép.");
        return s.strip();
    }

    @Transactional
    public void rate(long fee, String unit, long price, LocalDate date) {
        var f = db.queryForList("select kind,name,code from fee where id=? and active=1 for update", fee);
        need(!f.isEmpty(), "Khoản thu không còn hiệu lực.");
        if (f.get(0).get("kind").equals("GIFT")) {
            unit = "GIFT";
            price = 0;
        } else {
            need(Set.of("AREA", "PERSON", "FLAT").contains(unit) && price > 0, "Đơn giá bắt buộc phải dương.");
            String n = f.get(0).get("name").toString();
            Object codeObj = f.get(0).get("code");
            String code = codeObj == null ? "" : codeObj.toString();
            if (code.equalsIgnoreCase("KT-1") || code.equalsIgnoreCase("PHI_DICH_VU") || n.equalsIgnoreCase("Phí dịch vụ")) {
                need(unit.equals("AREA") && price >= 2500 && price <= 16500, "Phí dịch vụ từ 2.500 đến 16.500 đồng/m².");
            }
            if (code.equalsIgnoreCase("PHI_QUAN_LY") || n.equalsIgnoreCase("Phí quản lý")) {
                need(unit.equals("AREA") && price >= 7000, "Phí quản lý tối thiểu 7.000 đồng/m².");
            }
        }
        db.update("insert into fee_rate(fee_id,unit,price,effective) values(?,?,?,?)", fee, unit, price, date);
    }

    @Transactional
    public long open(long fee, String name, String period, LocalDate starts, LocalDate deadline) {
        need(!deadline.isBefore(starts), "Hạn đóng không được trước ngày bắt đầu.");
        var rates = db.queryForList(
                "select t.unit,t.price from fee_rate t join fee f on f.id=t.fee_id where f.active=1 and f.id=? and t.effective<=? order by t.effective desc limit 1",
                fee, starts);
        need(!rates.isEmpty(), "Chưa có mức thu hiệu lực tại đầu kỳ.");
        var rate = rates.get(0);
        String unit = rate.get("unit").toString();
        long price = ((Number) rate.get("price")).longValue();
        db.update("insert into collection_round(fee_id,name,period_key,starts,deadline) values(?,?,?,?,?)",
                fee, text(name, 150), text(period, 30), starts, deadline);
        long rid = id();
        var households = db.queryForList(
                "select h.id,h.area_sqm,(select count(*) from resident p where p.household_id=h.id and p.status='Đang ở') as persons from household h where h.active=1 order by h.id");
        need(!households.isEmpty(), "Chưa có hộ đang cư trú.");
        List<Object[]> batch = new ArrayList<>();
        for (var h : households) {
            batch.add(new Object[]{rid, h.get("id"),
                    FeeMath.due(unit, price, (BigDecimal) h.get("area_sqm"), ((Number) h.get("persons")).longValue())});
        }
        db.batchUpdate("insert into obligation(round_id,household_id,due) values(?,?,?)", batch);
        return rid;
    }

    @Transactional
    public long pay(long household, Map<Long, Long> amounts, String method, String request, String collector) {
        need(Set.of("CASH", "BANK").contains(method), "Chọn tiền mặt hoặc chuyển khoản.");
        need(!amounts.isEmpty() && amounts.size() <= 100, "Chọn từ một đến 100 khoản.");
        try {
            UUID.fromString(request);
        } catch (Exception e) {
            throw new IllegalArgumentException("Phiếu gửi không hợp lệ.");
        }
        db.update("insert into receipt(household_id,request_key,collector,method) values(?,?,?,?)",
                household, request, collector, method);
        long receipt = id();
        for (var entry : new TreeMap<>(amounts).entrySet()) {
            long oid = entry.getKey(), v = entry.getValue();
            need(v > 0 && v <= 999999999999999L, "Số tiền phải là số nguyên dương hợp lệ.");
            var rows = db.queryForList(
                    "select o.due,o.paid,f.kind from obligation o join collection_round c on c.id=o.round_id join fee f on f.id=c.fee_id where o.id=? and o.household_id=? and c.closed=0 and c.starts<=current_date for update",
                    oid, household);
            need(!rows.isEmpty(), "Khoản thu không thuộc hộ, chưa mở hoặc đã đóng kỳ.");
            var row = rows.get(0);
            long left = ((Number) row.get("due")).longValue() - ((Number) row.get("paid")).longValue();
            need("GIFT".equals(row.get("kind")) || v <= left, "Tiền thu vượt dư nợ. Giao dịch không được ghi.");
            db.update("update obligation set paid=paid+? where id=?", v, oid);
            db.update("insert into receipt_line(receipt_id,obligation_id,amount) values(?,?,?)", receipt, oid, v);
        }
        return receipt;
    }

    @Transactional
    public void cancel(long receipt, String reason, String by) {
        reason = text(reason, 250);
        need(reason.length() >= 5, "Lý do hủy cần ít nhất 5 ký tự.");
        Long closedLines = db.queryForObject(
                "select count(*) from receipt_line l join obligation o on o.id=l.obligation_id "
                + "join collection_round c on c.id=o.round_id where l.receipt_id=? and c.closed=1",
                Long.class, receipt);
        need(closedLines == null || closedLines == 0, "Không thể hủy biên lai thuộc đợt thu đã đóng kỳ.");
        int count = db.update(
                "update receipt set voided=1,void_reason=?,void_by=?,void_at=current_timestamp where id=? and voided=0",
                reason, by, receipt);
        need(count == 1, "Không tồn tại hoặc đã hủy biên lai.");
        for (var row : db.queryForList("select obligation_id,amount from receipt_line where receipt_id=? order by obligation_id", receipt)) {
            db.update("update obligation set paid=paid-? where id=?", row.get("amount"), row.get("obligation_id"));
        }
    }
}
