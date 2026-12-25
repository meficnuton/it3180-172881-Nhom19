package vn.bluemoon;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Kiểm thử xoay bảng báo cáo Quỹ tự nguyện (ReportBook.pivot). */
class ReportBookTest {

    @Test
    @DisplayName("UC020: dòng 'Tổng cộng' luôn nằm ở cuối bảng kể cả khi có căn hộ bắt đầu bằng chữ U-Z (V101)")
    void pivotPlacesTotalRowAtBottomEvenWithApartmentV101() {
        ReportBook.Grid input = new ReportBook.Grid(
                List.of("Căn hộ", "Quỹ", "Đóng góp"),
                List.of(
                        List.of("V101", "Quỹ khuyến học", "50000"),
                        List.of("A101", "Quỹ khuyến học", "25000"),
                        List.of("B202", "Quỹ vì người nghèo", "100000"),
                        List.of("A101", "Quỹ vì người nghèo", "30000")
                )
        );

        ReportBook.Grid out = ReportBook.pivot(input);

        assertEquals(List.of("Căn hộ", "Quỹ khuyến học", "Quỹ vì người nghèo"), out.columns());
        assertEquals(4, out.rows().size());
        assertEquals(List.of("A101", "25000", "30000"), out.rows().get(0));
        assertEquals(List.of("B202", "0", "100000"), out.rows().get(1));
        assertEquals(List.of("V101", "50000", "0"), out.rows().get(2));
        assertEquals(List.of("Tổng cộng", "75000", "130000"), out.rows().get(3));
    }
}
