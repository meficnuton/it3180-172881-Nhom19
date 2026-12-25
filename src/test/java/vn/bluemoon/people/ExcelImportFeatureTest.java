package vn.bluemoon.people;

import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Kiểm thử theo tính năng cho UC009: nhập hộ và nhân khẩu từ Excel.
 * FakeJdbc giả lập CSDL để kiểm tra số dòng đã đọc / đã lưu và danh sách lỗi theo từng dòng Excel.
 */
class ExcelImportFeatureTest {

    private byte[] template() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        new ExcelImportService(new PeopleService(new FakeJdbc())).writeTemplate(out);
        return out.toByteArray();
    }

    @Test
    @DisplayName("UC009: tệp mẫu có đúng hai sheet và đúng dòng tiêu đề")
    void uc009_templateHasExpectedSheets() throws IOException {
        ExcelImportService.Result result = importWith(template(), new FakeJdbc());

        assertEquals(1, result.getHouseholdRead());
        assertEquals(2, result.getResidentRead());
        assertFalse(result.isFatal());
        assertEquals(0, result.errorCount());
    }

    @Test
    @DisplayName("UC009: tệp mẫu nhập được vào CSDL trống, không phát sinh lỗi")
    void uc009_templateImportsCleanly() throws IOException {
        FakeJdbc db = new FakeJdbc();
        db.count = 0;
        ExcelImportService.Result result = importWith(template(), db);

        assertEquals(1, result.getHouseholdSaved());
        assertEquals(2, result.getResidentSaved());
        assertEquals(0, result.errorCount());
    }

    @Test
    @DisplayName("UC009: thiếu sheet bắt buộc thì dừng và báo lỗi cấu trúc")
    void uc009_missingSheetIsFatal() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            wb.createSheet("Ho").createRow(0).createCell(0).setCellValue("Mã hộ");
            wb.write(out);
            file = out.toByteArray();
        }
        ExcelImportService.Result result = importWith(file, new FakeJdbc());

        assertTrue(result.isFatal());
        assertTrue(result.getFatal().contains("hai sheet"));
    }

    @Test
    @DisplayName("UC009: sai cấu trúc cột so với mẫu thì dừng và yêu cầu tải lại tệp mẫu")
    void uc009_wrongHeadersIsFatal() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet ho = wb.createSheet(ExcelImportService.SHEET_HOUSEHOLD);
            Row h = ho.createRow(0);
            h.createCell(0).setCellValue("Mã hộ");
            h.createCell(1).setCellValue("Sai cột");
            Sheet nk = wb.createSheet(ExcelImportService.SHEET_RESIDENT);
            nk.createRow(0).createCell(0).setCellValue("Mã hộ");
            wb.write(out);
            file = out.toByteArray();
        }
        ExcelImportService.Result result = importWith(file, new FakeJdbc());

        assertTrue(result.isFatal());
        assertTrue(result.getFatal().contains("cấu trúc cột"));
    }

    @Test
    @DisplayName("UC009: dòng hộ trùng số căn hộ bị bỏ qua, dòng hợp lệ vẫn được lưu")
    void uc009_duplicateApartmentRowReported() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet ho = wb.createSheet(ExcelImportService.SHEET_HOUSEHOLD);
            String[] headers = {"Mã hộ", "Số căn hộ", "Tầng", "Diện tích (m2)", "Chủ hộ", "SĐT",
                    "Tổ dân phố", "Ngày vào ở"};
            Row header = ho.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            householdRow(ho, 1, "HK-A0901", "P0901", "68.5", "Lê Văn An");
            householdRow(ho, 2, "HK-A0902", "P0901", "70", "Lê Văn Bình");

            Sheet nk = wb.createSheet(ExcelImportService.SHEET_RESIDENT);
            String[] rh = {"Mã hộ", "Họ tên", "Ngày sinh", "Giới tính", "CCCD", "Quan hệ", "Trạng thái",
                    "Loại cư trú", "SĐT"};
            Row r0 = nk.createRow(0);
            for (int i = 0; i < rh.length; i++) {
                r0.createCell(i).setCellValue(rh[i]);
            }
            wb.write(out);
            file = out.toByteArray();
        }
        FakeJdbc db = new FakeJdbc();
        db.count = 0;
        ExcelImportService.Result result = importWith(file, db);

        assertEquals(2, result.getHouseholdRead());
        assertEquals(1, result.getHouseholdSaved());
        assertEquals(1, result.errorCount());
        assertEquals(3, result.getErrors().get(0).getRow());
        assertEquals("Số căn hộ", result.getErrors().get(0).getColumn());
        assertTrue(result.getErrors().get(0).getMessage().contains("trùng"));
    }

    @Test
    @DisplayName("UC009: ô Tầng không phải số nguyên không làm sập toàn bộ tệp, chỉ báo lỗi dòng đó")
    void uc009_nonNumericFloorReportedWithoutCrashingWorkbook() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet ho = wb.createSheet(ExcelImportService.SHEET_HOUSEHOLD);
            String[] headers = {"Mã hộ", "Số căn hộ", "Tầng", "Diện tích (m2)", "Chủ hộ", "SĐT",
                    "Tổ dân phố", "Ngày vào ở"};
            Row header = ho.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            Row bad = ho.createRow(1);
            bad.createCell(0).setCellValue("HK-BAD-FLOOR");
            bad.createCell(1).setCellValue("P0101");
            bad.createCell(2).setCellValue("Tầng 1");
            bad.createCell(3).setCellValue("60");
            bad.createCell(4).setCellValue("Nguyễn Văn A");
            bad.createCell(5).setCellValue("0912345678");
            bad.createCell(6).setCellValue("Tổ 1");
            bad.createCell(7).setCellValue("01/01/2024");
            householdRow(ho, 2, "HK-GOOD-01", "P0903", "70", "Nguyễn Văn B");

            Sheet nk = wb.createSheet(ExcelImportService.SHEET_RESIDENT);
            String[] rh = {"Mã hộ", "Họ tên", "Ngày sinh", "Giới tính", "CCCD", "Quan hệ", "Trạng thái",
                    "Loại cư trú", "SĐT"};
            Row r0 = nk.createRow(0);
            for (int i = 0; i < rh.length; i++) {
                r0.createCell(i).setCellValue(rh[i]);
            }
            wb.write(out);
            file = out.toByteArray();
        }
        FakeJdbc db = new FakeJdbc();
        db.count = 0;
        ExcelImportService.Result result = importWith(file, db);

        assertFalse(result.isFatal());
        assertEquals(2, result.getHouseholdRead());
        assertEquals(1, result.getHouseholdSaved());
        assertEquals(1, result.errorCount());
        assertEquals("Tầng", result.getErrors().get(0).getColumn());
    }

    @Test
    @DisplayName("UC009: nhân khẩu có ngày sinh sai định dạng bị báo lỗi kèm số dòng Excel")
    void uc009_badBirthDateReported() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet ho = wb.createSheet(ExcelImportService.SHEET_HOUSEHOLD);
            String[] headers = {"Mã hộ", "Số căn hộ", "Tầng", "Diện tích (m2)", "Chủ hộ", "SĐT",
                    "Tổ dân phố", "Ngày vào ở"};
            Row header = ho.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            householdRow(ho, 1, "HK-A0902", "P0902", "68.5", "Lê Văn An");

            Sheet nk = wb.createSheet(ExcelImportService.SHEET_RESIDENT);
            String[] rh = {"Mã hộ", "Họ tên", "Ngày sinh", "Giới tính", "CCCD", "Quan hệ", "Trạng thái",
                    "Loại cư trú", "SĐT"};
            Row r0 = nk.createRow(0);
            for (int i = 0; i < rh.length; i++) {
                r0.createCell(i).setCellValue(rh[i]);
            }
            Row bad = nk.createRow(1);
            bad.createCell(0).setCellValue("HK-A0902");
            bad.createCell(1).setCellValue("Lê Văn An");
            bad.createCell(2).setCellValue("không phải ngày");
            bad.createCell(3).setCellValue("Nam");
            wb.write(out);
            file = out.toByteArray();
        }
        ExcelImportService.Result result = importWith(file, new FakeJdbc());

        assertEquals(1, result.getResidentRead());
        assertEquals(0, result.getResidentSaved());
        assertEquals(1, result.errorCount());
        assertEquals("Ngày sinh", result.getErrors().get(0).getColumn());
    }

    @Test
    @DisplayName("UC009: tên hộ ở sheet nhân khẩu không tồn tại thì báo lỗi Mã hộ")
    void uc009_unknownHouseholdCodeReported() throws IOException {
        byte[] file;
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet ho = wb.createSheet(ExcelImportService.SHEET_HOUSEHOLD);
            String[] headers = {"Mã hộ", "Số căn hộ", "Tầng", "Diện tích (m2)", "Chủ hộ", "SĐT",
                    "Tổ dân phố", "Ngày vào ở"};
            Row header = ho.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                header.createCell(i).setCellValue(headers[i]);
            }
            Sheet nk = wb.createSheet(ExcelImportService.SHEET_RESIDENT);
            String[] rh = {"Mã hộ", "Họ tên", "Ngày sinh", "Giới tính", "CCCD", "Quan hệ", "Trạng thái",
                    "Loại cư trú", "SĐT"};
            Row r0 = nk.createRow(0);
            for (int i = 0; i < rh.length; i++) {
                r0.createCell(i).setCellValue(rh[i]);
            }
            Row bad = nk.createRow(1);
            bad.createCell(0).setCellValue("HK-KHONG-CO");
            bad.createCell(1).setCellValue("Nguyễn Văn X");
            bad.createCell(2).setCellValue("01/01/1990");
            bad.createCell(3).setCellValue("Nam");
            wb.write(out);
            file = out.toByteArray();
        }
        ExcelImportService.Result result = importWith(file, new FakeJdbc());

        assertEquals(1, result.errorCount());
        assertEquals("Mã hộ", result.getErrors().get(0).getColumn());
    }

    @Test
    @DisplayName("UC009: chuẩn hóa trạng thái, loại cư trú và giới tính theo quy ước tiếng Việt")
    void uc009_valueNormalisation() {
        assertEquals("Đang ở", ExcelImportService.normalizeStatus("", ""));
        assertEquals("Tạm vắng", ExcelImportService.normalizeStatus("tạm vắng", ""));
        assertEquals("Đã chuyển đi", ExcelImportService.normalizeStatus("Đã chuyển đi", ""));
        assertEquals("Tạm trú", ExcelImportService.normalizeRegistration("tạm trú", "Đang ở"));
        assertEquals("Thường trú", ExcelImportService.normalizeRegistration("", "Đang ở"));
        assertEquals("Nữ", ExcelImportService.normalizeGender("nu", "Vợ"));
        assertEquals("Nam", ExcelImportService.normalizeGender("Nam", "Chủ hộ"));
        assertEquals(null, ExcelImportService.normalizeGender("", "Con"));
    }

    @Test
    @DisplayName("UC009: ngày kiểu dd/MM/yyyy và ngày kiểu Excel đều đọc đúng")
    void uc009_readsBothDateStyles() {
        assertEquals(LocalDate.of(1992, 8, 20), vn.bluemoon.web.Dates.parse("20/08/1992"));
        assertEquals(LocalDate.of(2026, 11, 1), vn.bluemoon.web.Dates.parse("2026-11-01"));
    }

    private void householdRow(Sheet sheet, int index, String code, String apartment, String sqm, String owner) {
        Row row = sheet.createRow(index);
        row.createCell(0).setCellValue(code);
        row.createCell(1).setCellValue(apartment);
        row.createCell(2).setCellValue("9");
        row.createCell(3).setCellValue(sqm);
        row.createCell(4).setCellValue(owner);
        row.createCell(5).setCellValue("0912345678");
        row.createCell(6).setCellValue("Tổ 1");
        row.createCell(7).setCellValue("01/01/2024");
    }

    private ExcelImportService.Result importWith(byte[] file, FakeJdbc db) {
        ExcelImportService service = new ExcelImportService(new PeopleService(db));
        return service.importWorkbook(new ByteArrayInputStream(file));
    }
}
