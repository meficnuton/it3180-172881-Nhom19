package vn.bluemoon;

import java.math.BigDecimal;
import java.math.RoundingMode;

final class FeeMath {
    private FeeMath() {
    }

    static long due(String unit, long price, BigDecimal area, long persons) {
        BigDecimal multiplier = switch (unit) {
            case "AREA" -> {
                Ledger.need(area != null && area.signum() > 0,
                        "Hộ thiếu diện tích, cần sửa trước khi mở đợt.");
                yield area;
            }
            case "PERSON" -> BigDecimal.valueOf(persons);
            case "FLAT" -> BigDecimal.ONE;
            case "GIFT" -> BigDecimal.ZERO;
            default -> throw new IllegalArgumentException("Đơn vị không hợp lệ.");
        };
        return multiplier.multiply(BigDecimal.valueOf(price))
                .setScale(0, RoundingMode.HALF_UP)
                .longValueExact();
    }
}
