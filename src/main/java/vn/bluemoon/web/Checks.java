package vn.bluemoon.web;

import java.math.BigDecimal;
import java.util.regex.Pattern;

/** Các kiểm tra chuỗi dùng chung cho biểu mẫu. */
public final class Checks {

    public static final Pattern PHONE = Pattern.compile("^0\\d{9}$");
    public static final Pattern USERNAME = Pattern.compile("^[A-Za-z0-9_]{4,30}$");
    public static final Pattern IDENTITY = Pattern.compile("^\\d{12}$");
    public static final Pattern HOUSEHOLD_CODE = Pattern.compile("^[A-Za-z0-9._\\-]{2,45}$");

    private Checks() {
    }

    public static String trim(String value) {
        return value == null ? "" : value.trim();
    }

    public static boolean blank(String value) {
        return value == null || value.isBlank();
    }

    /** Trả về null nếu chuỗi rỗng để cột UNIQUE nhận NULL thay vì nhiều chuỗi rỗng trùng nhau. */
    public static String nullIfBlank(String value) {
        return blank(value) ? null : value.trim();
    }

    public static boolean tooLong(String value, int max) {
        return value != null && value.trim().length() > max;
    }

    public static Integer toInteger(String value) {
        if (blank(value)) {
            return null;
        }
        try {
            return Integer.valueOf(value.trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    public static BigDecimal toDecimal(String value) {
        if (blank(value)) {
            return null;
        }
        try {
            return new BigDecimal(value.trim().replace(" ", "").replace(",", "."));
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
