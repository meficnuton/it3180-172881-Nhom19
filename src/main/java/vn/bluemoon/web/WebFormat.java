package vn.bluemoon.web;

import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.text.DecimalFormat;
import java.text.DecimalFormatSymbols;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

/** Định dạng hiển thị dùng chung: ngày dd/MM/yyyy, tiền 1.250.000 đ, diện tích 75,50 m2. */
@Component("fmt")
public class WebFormat {

    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter DATE_TIME = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DecimalFormatSymbols VN = DecimalFormatSymbols.getInstance(new Locale("vi", "VN"));

    public String date(LocalDate value) {
        return value == null ? "" : DATE.format(value);
    }

    /** Giá trị cho ô input type="date". */
    public String iso(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    public String dateTime(LocalDateTime value) {
        return value == null ? "" : DATE_TIME.format(value);
    }

    public String money(BigDecimal value) {
        if (value == null) {
            return "0 \u0111";
        }
        DecimalFormat format = new DecimalFormat("#,##0", VN);
        return format.format(value) + " \u0111";
    }

    public String money(long value) {
        return money(BigDecimal.valueOf(value));
    }

    public String area(BigDecimal value) {
        if (value == null) {
            return "";
        }
        DecimalFormat format = new DecimalFormat("#,##0.00", VN);
        return format.format(value);
    }

    public String percent(long part, long total) {
        if (total <= 0) {
            return "0%";
        }
        DecimalFormat format = new DecimalFormat("0.0", VN);
        return format.format(part * 100.0 / total) + "%";
    }
}
