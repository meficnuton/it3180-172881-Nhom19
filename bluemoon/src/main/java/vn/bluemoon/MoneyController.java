package vn.bluemoon;

import java.security.Principal;
import java.time.LocalDate;
import java.util.*;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class MoneyController {
    final JdbcTemplate db;
    final Ledger ledger;

    MoneyController(JdbcTemplate db, Ledger ledger) {
        this.db = db;
        this.ledger = ledger;
    }

    @GetMapping({"/fees", "/rates"})
    String fees(Authentication a, Model m) {
        m.addAttribute("admin", a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_ADMIN")));
        m.addAttribute("fees", db.queryForList("select * from fee order by id"));
        m.addAttribute("rates", db.queryForList(
                "select f.name,t.unit,t.price,t.effective,lead(t.effective) over(partition by f.id order by t.effective) as next_date "
                        + "from fee_rate t join fee f on f.id=t.fee_id order by f.name,t.effective desc"));
        return "fees";
    }

    @PostMapping("/fees")
    String fee(@RequestParam String name, @RequestParam String kind,
               @RequestParam(defaultValue = "") String code,
               @RequestParam(defaultValue = "") String description) {
        Ledger.need(Set.of("GIFT", "MANDATORY").contains(kind), "Loại khoản thu không hợp lệ.");
        String key = code.isBlank() ? "KT-" + UUID.randomUUID().toString().substring(0, 8) : Ledger.text(code, 40);
        Ledger.need(description.length() <= 400, "Mô tả không quá 400 ký tự.");
        db.update("insert into fee(name,kind,code,description) values(?,?,?,?)",
                Ledger.text(name, 150), kind, key, description);
        return "redirect:/fees";
    }

    @PostMapping("/fees/{id}")
    String edit(@PathVariable long id, @RequestParam String name,
                @RequestParam(defaultValue = "") String description,
                @RequestParam(defaultValue = "false") boolean active) {
        Ledger.need(description.length() <= 400, "Mô tả quá dài.");
        db.update("update fee set name=?,description=?,active=? where id=?",
                Ledger.text(name, 150), description, active, id);
        return "redirect:/fees";
    }

    @Transactional
    @PostMapping("/fees/{id}/remove")
    String remove(@PathVariable long id) {
        Ledger.need(db.queryForObject("select count(*) from collection_round where fee_id=?", Long.class, id) == 0,
                "Khoản đã mở đợt chỉ được ngừng áp dụng.");
        db.update("delete from fee_rate where fee_id=?", id);
        db.update("delete from fee where id=?", id);
        return "redirect:/fees";
    }

    @PostMapping("/rates")
    String rate(@RequestParam long fee, @RequestParam String unit,
                @RequestParam long price, @RequestParam LocalDate effective) {
        ledger.rate(fee, unit, price, effective);
        return "redirect:/rates";
    }

    @GetMapping("/rounds")
    String rounds(Model m) {
        m.addAttribute("fees", db.queryForList("select * from fee where active=1"));
        m.addAttribute("rows", db.queryForList(
                "select c.*,f.name fee_name,(select count(*) from obligation where round_id=c.id) households,"
                        + "(select sum(due) from obligation where round_id=c.id) total "
                        + "from collection_round c join fee f on f.id=c.fee_id order by c.id desc"));
        return "rounds";
    }

    @PostMapping("/rounds")
    String open(@RequestParam long fee, @RequestParam String name, @RequestParam String period,
                @RequestParam LocalDate starts, @RequestParam LocalDate deadline) {
        ledger.open(fee, name, period, starts, deadline);
        return "redirect:/rounds";
    }

    @PostMapping("/rounds/{id}/close")
    String close(@PathVariable long id) {
        db.update("update collection_round set closed=1 where id=?", id);
        return "redirect:/rounds";
    }

    @GetMapping("/payments")
    String form(@RequestParam(required = false) Long household,
                @RequestParam(defaultValue = "") String q,
                Authentication a, Model m) {
        m.addAttribute("q", q);
        m.addAttribute("cashier", a.getAuthorities().stream().anyMatch(g -> g.getAuthority().equals("ROLE_CASHIER")));
        m.addAttribute("houses", db.queryForList(
                "select id,code,apartment,owner_name from household where active=1 and (owner_name like ? or apartment like ? or code like ?) order by apartment limit 500",
                "%" + q + "%", "%" + q + "%", "%" + q + "%"));
        m.addAttribute("household", household);
        m.addAttribute("nonce", UUID.randomUUID().toString());
        m.addAttribute("items", household == null ? List.of() : db.queryForList(
                "select o.id,c.name,f.kind,o.due,o.paid,greatest(o.due-o.paid,0) balance "
                        + "from obligation o join collection_round c on c.id=o.round_id join fee f on f.id=c.fee_id "
                        + "where o.household_id=? and c.closed=0 and c.starts<=current_date and (f.kind='GIFT' or o.due>o.paid) order by c.starts",
                household));
        return "payments";
    }

    @PostMapping("/payments")
    String pay(@RequestParam long household, @RequestParam String method, @RequestParam String nonce,
               @RequestParam Map<String, String> body, Principal p) {
        Map<Long, Long> lines = new HashMap<>();
        for (var e : body.entrySet()) {
            if (e.getKey().startsWith("sum_") && !e.getValue().isBlank()) {
                try {
                    lines.put(Long.parseLong(e.getKey().substring(4)), Long.parseLong(e.getValue()));
                } catch (NumberFormatException bad) {
                    throw new IllegalArgumentException("Tiền thu phải là số nguyên VNĐ.");
                }
            }
        }
        long id = ledger.pay(household, lines, method, nonce, p.getName());
        return "redirect:/receipts/" + id;
    }

    @GetMapping("/receipts")
    String receipts(Model m) {
        m.addAttribute("rows", db.queryForList(
                "select r.*,h.apartment,(select sum(amount) from receipt_line where receipt_id=r.id) total "
                        + "from receipt r join household h on h.id=r.household_id order by r.id desc limit 500"));
        return "receipts";
    }

    @GetMapping("/receipts/{id}")
    String receipt(@PathVariable long id, Model m) {
        var rows = db.queryForList(
                "select r.*,h.owner_name,h.apartment from receipt r join household h on h.id=r.household_id where r.id=?",
                id);
        Ledger.need(!rows.isEmpty(), "Không có biên lai này.");
        m.addAttribute("r", rows.get(0));
        m.addAttribute("lines", db.queryForList(
                "select c.name,l.amount from receipt_line l join obligation o on o.id=l.obligation_id join collection_round c on c.id=o.round_id where receipt_id=?",
                id));
        Long total = db.queryForObject("select sum(amount) from receipt_line where receipt_id=?", Long.class, id);
        m.addAttribute("total", total == null ? 0L : total);
        return "receipt";
    }

    @PostMapping("/receipts/{id}/void")
    String cancel(@PathVariable long id, @RequestParam String reason, Principal p) {
        ledger.cancel(id, reason, p.getName());
        return "redirect:/receipts/" + id;
    }
}
