package vn.bluemoon;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FeeMathTest {
    @Test
    @DisplayName("UC012: tính phí theo diện tích m²")
    void areaSnapshot() {
        assertEquals(600000, FeeMath.due("AREA", 10000, new BigDecimal("60"), 2));
    }

    @Test
    @DisplayName("UC012: quỹ tự nguyện luôn có số phải thu bằng 0")
    void voluntaryNeverCreatesDebt() {
        assertEquals(0, FeeMath.due("GIFT", 0, new BigDecimal("60"), 2));
    }

    @Test
    @DisplayName("UC012: tính phí theo số nhân khẩu đang ở")
    void perResident() {
        assertEquals(3000, FeeMath.due("PERSON", 1500, BigDecimal.ONE, 2));
    }

    @Test
    @DisplayName("UC012: tính phí đồng mức theo hộ")
    void flatPerHousehold() {
        assertEquals(9900, FeeMath.due("FLAT", 9900, BigDecimal.TEN, 6));
    }

    @Test
    @DisplayName("UC012: diện tích null hoặc <= 0 báo lỗi nghiệp vụ IllegalArgumentException, không NPE")
    void areaNullOrNonPositiveRejected() {
        assertThrows(IllegalArgumentException.class, () -> FeeMath.due("AREA", 10000, null, 2));
        assertThrows(IllegalArgumentException.class, () -> FeeMath.due("AREA", 10000, BigDecimal.ZERO, 2));
        assertThrows(IllegalArgumentException.class, () -> FeeMath.due("AREA", 10000, new BigDecimal("-5"), 2));
    }
}
