package vn.bluemoon.web;

import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.time.format.DateTimeParseException;

/** Chuyển đổi ngày giữa biểu mẫu HTML (yyyy-MM-dd) và kiểu LocalDate. */
public final class Dates {

    private static final DateTimeFormatter DMY = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private Dates() {
    }

    /** Nhận cả yyyy-MM-dd (ô date của HTML) và dd/MM/yyyy (nhập tay), trả null nếu không đọc được. */
    public static LocalDate parse(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.trim();
        try {
            return LocalDate.parse(text);
        } catch (DateTimeParseException ignored) {
            // thử định dạng người dùng quen thuộc
        }
        try {
            return LocalDate.parse(text, DMY);
        } catch (DateTimeParseException ignored) {
            return null;
        }
    }

    /** Giá trị cho ô input type="date". */
    public static String iso(LocalDate value) {
        return value == null ? "" : value.toString();
    }

    public static String dmy(LocalDate value) {
        return value == null ? "" : DMY.format(value);
    }
}
