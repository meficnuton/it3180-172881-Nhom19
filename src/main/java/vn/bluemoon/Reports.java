package vn.bluemoon;

import com.lowagie.text.*;
import com.lowagie.text.pdf.*;
import java.io.*;
import java.util.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.*;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Controller;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.*;

@Controller
class Reports {
    final ReportBook book;

    Reports(ReportBook b) {
        book = b;
    }

    String role(Authentication a) {
        return a.getAuthorities().iterator().next().getAuthority().substring(5);
    }

    @GetMapping("/reconcile")
    String reconcile() {
        return "redirect:/reports?view=cash";
    }

    @GetMapping("/reports")
    String report(@RequestParam Map<String, String> q, Authentication a, Model m) {
        String view = q.getOrDefault("view", role(a).equals("LEADER") ? "progress" : "debt");
        var g = book.build(view, q, a);
        if (view.equals("progress")) {
            var all = new HashMap<>(q);
            all.remove("status");
            var base = q.getOrDefault("status", "").isBlank() ? g : book.build(view, all, a);
            long eligible = base.rows().stream().filter(r -> !r.get(4).equals("0")).count();
            long done = base.rows().stream().filter(r -> !r.get(4).equals("0") && r.get(7).equals("Đã đóng")).count();
            m.addAttribute("summary", "Hoàn thành nghĩa vụ bắt buộc: " + done + " / " + eligible
                    + (eligible == 0 ? "" : " (" + Math.round(100.0 * done / eligible) + "%)"));
        } else if (view.equals("debt")) {
            long balance = g.rows().stream().mapToLong(r -> Long.parseLong(r.get(6))).sum();
            m.addAttribute("summary", "Tổng nợ trong phạm vi chọn: " + balance + " đồng");
        }
        m.addAttribute("g", g);
        m.addAttribute("view", view);
        m.addAttribute("q", q);
        m.addAttribute("role", role(a));
        return "reports";
    }

    @GetMapping("/reports/export/{fmt}")
    ResponseEntity<byte[]> export(@PathVariable String fmt, @RequestParam Map<String, String> q, Authentication a) throws Exception {
        String view = q.getOrDefault("view", role(a).equals("LEADER") ? "progress" : "debt");
        var g = book.build(view, q, a);
        String filters = "Bộ lọc: " + q.entrySet().stream()
                .filter(e -> Set.of("view", "h", "floor", "round", "from", "to", "day", "collector", "kind", "status", "fee").contains(e.getKey()) && !e.getValue().isBlank())
                .map(e -> e.getKey() + "=" + e.getValue())
                .collect(java.util.stream.Collectors.joining(", "));
        String stamp = java.time.LocalDate.now().toString();
        var out = new ByteArrayOutputStream();
        String mime;

        if (fmt.equals("xlsx")) {
            mime = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
            try (var wb = new XSSFWorkbook()) {
                var sh = wb.createSheet("BlueMoon");
                sh.createRow(0).createCell(0).setCellValue("BAN QUẢN TRỊ CHUNG CƯ BLUEMOON");
                sh.createRow(1).createCell(0).setCellValue("Báo cáo ngày " + stamp);
                sh.createRow(2).createCell(0).setCellValue(filters);
                var row = sh.createRow(3);
                for (int i = 0; i < g.columns().size(); i++) {
                    row.createCell(i).setCellValue(g.columns().get(i));
                    sh.setColumnWidth(i, 23 * 256);
                }
                Set<String> numericCols = Set.of("Phải thu", "Đã nộp", "Còn nợ", "Thực thu", "Kế hoạch", "Số người", "Giá trị gốc", "Số tiền");
                int n = 4;
                for (var values : g.rows()) {
                    var r = sh.createRow(n++);
                    for (int i = 0; i < values.size(); i++) {
                        var cell = r.createCell(i);
                        boolean isNumCol = numericCols.contains(g.columns().get(i)) || ("gifts".equals(view) && i > 0);
                        if (isNumCol && !values.get(i).isBlank()) {
                            cell.setCellValue(Double.parseDouble(values.get(i)));
                        } else {
                            cell.setCellValue(values.get(i));
                        }
                    }
                }
                sh.createFreezePane(0, 4);
                wb.write(out);
            }
        } else if (fmt.equals("pdf")) {
            mime = "application/pdf";
            var doc = new Document(PageSize.A4.rotate());
            PdfWriter.getInstance(doc, out);
            doc.open();
            byte[] font;
            try (var in = new ClassPathResource("fonts/NotoSans-Regular.ttf").getInputStream()) {
                font = in.readAllBytes();
            }
            var face = BaseFont.createFont("NotoSans-Regular.ttf", BaseFont.IDENTITY_H, true, false, font, null);
            var normal = new Font(face, 9);
            doc.add(new Paragraph("BlueMoon | Báo cáo nghiệp vụ", new Font(face, 17)));
            doc.add(new Paragraph("Ban quản trị chung cư BlueMoon · " + stamp, normal));
            doc.add(new Paragraph(filters, normal));
            var t = new PdfPTable(g.columns().size());
            t.setWidthPercentage(100);
            t.setSpacingBefore(12);
            for (String s : g.columns()) {
                t.addCell(new Phrase(s, normal));
            }
            t.setHeaderRows(1);
            for (var row : g.rows()) {
                for (String s : row) {
                    t.addCell(new Phrase(s, normal));
                }
            }
            if (g.rows().isEmpty()) {
                doc.add(new Paragraph("Không có dữ liệu trong phạm vi đã chọn.", normal));
            } else {
                doc.add(t);
            }
            doc.close();
        } else {
            throw new IllegalArgumentException("Chỉ hỗ trợ Excel hoặc PDF.");
        }
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(mime))
                .header("Content-Disposition", "attachment; filename=BlueMoon-" + view.replaceAll("[^a-z]", "") + "-" + stamp + "." + fmt)
                .body(out.toByteArray());
    }
}
