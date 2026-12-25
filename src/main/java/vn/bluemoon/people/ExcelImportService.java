package vn.bluemoon.people;

import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Nhập dữ liệu ban đầu từ tệp Excel .xlsx (UC009) và sinh tệp mẫu.
 * Hai sheet: "Ho" (hộ gia đình) và "Nhan khau" (nhân khẩu). Dòng lỗi bị bỏ qua,
 * các dòng hợp lệ vẫn được lưu; toàn bộ lỗi trả về kèm số dòng Excel.
 */
@Service
public class ExcelImportService {

    public static final String SHEET_HOUSEHOLD = "Ho";
    public static final String SHEET_RESIDENT = "Nhan khau";

    private static final String[] HOUSEHOLD_HEADERS = {
            "Mã hộ", "Số căn hộ", "Tầng", "Diện tích (m2)", "Chủ hộ", "SĐT", "Tổ dân phố", "Ngày vào ở"};
    private static final String[] RESIDENT_HEADERS = {
            "Mã hộ", "Họ tên", "Ngày sinh", "Giới tính", "CCCD", "Quan hệ", "Trạng thái", "Loại cư trú", "SĐT"};

    private final PeopleService people;

    public ExcelImportService(PeopleService people) {
        this.people = people;
    }

    /** Kết quả nhập: số dòng đã đọc, đã lưu và danh sách lỗi chi tiết. */
    public static class Result {
        private int householdRead;
        private int householdSaved;
        private int residentRead;
        private int residentSaved;
        private final List<RowError> errors = new ArrayList<>();
        private String fatal;

        public int getHouseholdRead() { return householdRead; }
        public int getHouseholdSaved() { return householdSaved; }
        public int getResidentRead() { return residentRead; }
        public int getResidentSaved() { return residentSaved; }
        public List<RowError> getErrors() { return errors; }
        public String getFatal() { return fatal; }
        public boolean isFatal() { return fatal != null; }
        public int errorCount() { return errors.size(); }
    }

    public static class RowError {
        private final String sheet;
        private final int row;
        private final String column;
        private final String message;

        public RowError(String sheet, int row, String column, String message) {
            this.sheet = sheet;
            this.row = row;
            this.column = column;
            this.message = message;
        }

        public String getSheet() { return sheet; }
        public int getRow() { return row; }
        public String getColumn() { return column; }
        public String getMessage() { return message; }
    }

    // ------------------------------------------------------------------ nhập dữ liệu

    public Result importWorkbook(InputStream in) {
        Result result = new Result();
        try (Workbook workbook = WorkbookFactory.create(in)) {
            Sheet households = workbook.getSheet(SHEET_HOUSEHOLD);
            Sheet residents = workbook.getSheet(SHEET_RESIDENT);
            if (households == null || residents == null) {
                result.fatal = "Tệp phải có đúng hai sheet tên \"" + SHEET_HOUSEHOLD + "\" và \""
                        + SHEET_RESIDENT + "\" theo mẫu.";
                return result;
            }
            if (!headersMatch(households, HOUSEHOLD_HEADERS) || !headersMatch(residents, RESIDENT_HEADERS)) {
                result.fatal = "Sai cấu trúc cột so với tệp mẫu. Tải lại tệp mẫu và giữ nguyên dòng tiêu đề.";
                return result;
            }
            Map<String, Long> idByCode = new java.util.HashMap<>();
            Map<String, LocalDate> moveIn = importHouseholds(households, result, idByCode);
            importResidents(residents, result, moveIn, idByCode);
            return result;
        } catch (IOException | RuntimeException ex) {
            result.fatal = "Không đọc được tệp .xlsx: " + ex.getMessage();
            return result;
        }
    }

    private boolean headersMatch(Sheet sheet, String[] expected) {
        Row header = sheet.getRow(sheet.getFirstRowNum());
        if (header == null) {
            return false;
        }
        for (int i = 0; i < expected.length; i++) {
            Cell cell = header.getCell(i);
            String text = cell == null ? "" : text(cell);
            if (!text.equalsIgnoreCase(expected[i])) {
                return false;
            }
        }
        return true;
    }

    private Map<String, LocalDate> importHouseholds(Sheet sheet, Result result, Map<String, Long> idByCode) {
        Map<String, LocalDate> moveInByCode = new HashMap<>();
        Set<String> codesInFile = new HashSet<>();
        Set<String> apartmentsInFile = new HashSet<>();
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || isBlankRow(row)) {
                continue;
            }
            int excelRow = r + 1;
            result.householdRead++;
            String code = text(row.getCell(0));
            String apartment = text(row.getCell(1));
            String floorText = text(row.getCell(2));
            String areaText = text(row.getCell(3));
            String owner = text(row.getCell(4));
            String phone = text(row.getCell(5));
            String area = text(row.getCell(6));
            LocalDate moveIn = date(row.getCell(7));

            String error = validateHousehold(code, apartment, areaText, owner, area);
            if (error != null) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Dữ liệu hộ", error));
                continue;
            }
            Integer floorNo = null;
            if (!floorText.isEmpty()) {
                try {
                    floorNo = Integer.valueOf(floorText.trim());
                } catch (NumberFormatException ex) {
                    result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Tầng",
                            "Tầng phải là số nguyên từ 1 đến 30."));
                    continue;
                }
                if (floorNo < 1 || floorNo > 30) {
                    result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Tầng",
                            "Tầng phải nằm trong khoảng từ 1 đến 30."));
                    continue;
                }
            }
            if (!phone.isEmpty() && !phone.matches("^0\\d{9}$")) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "SĐT",
                        "Số điện thoại phải gồm 10 chữ số và bắt đầu bằng 0."));
                continue;
            }
            if (!codesInFile.add(code)) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Mã hộ",
                        "Mã hộ trùng với dòng phía trên trong cùng tệp."));
                continue;
            }
            if (!apartmentsInFile.add(apartment)) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Số căn hộ",
                        "Số căn hộ trùng với dòng phía trên trong cùng tệp."));
                continue;
            }
            if (people.codeTaken(code, null) || people.apartmentTaken(apartment, null)) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "Mã hộ/Số căn hộ",
                        "Mã hộ hoặc số căn hộ đã có hộ đang cư trú trong hệ thống."));
                continue;
            }
            Household h = new Household();
            h.setCode(code);
            h.setApartment(apartment);
            h.setOwnerName(owner);
            h.setAreaSqm(new BigDecimal(areaText.trim().replace(",", ".")));
            h.setFloorNo(floorNo);
            h.setPhone(phone.isEmpty() ? null : phone);
            h.setArea(area);
            try {
                long householdId = people.insertHousehold(h);
                idByCode.put(code, householdId);
                result.householdSaved++;
                if (moveIn != null) {
                    moveInByCode.put(code, moveIn);
                }
            } catch (RuntimeException ex) {
                result.errors.add(new RowError(SHEET_HOUSEHOLD, excelRow, "CSDL",
                        "Không lưu được hộ: " + ex.getMessage()));
            }
        }
        return moveInByCode;
    }

    private void importResidents(Sheet sheet, Result result, Map<String, LocalDate> moveInByCode,
                                 Map<String, Long> idByCode) {
        Set<String> identitiesInFile = new HashSet<>();
        for (int r = sheet.getFirstRowNum() + 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null || isBlankRow(row)) {
                continue;
            }
            int excelRow = r + 1;
            result.residentRead++;
            String code = text(row.getCell(0));
            String fullName = text(row.getCell(1));
            LocalDate birth = date(row.getCell(2));
            String gender = text(row.getCell(3));
            String identity = text(row.getCell(4));
            String relation = text(row.getCell(5));
            String status = text(row.getCell(6));
            String registration = text(row.getCell(7));
            String phone = text(row.getCell(8));

            Long knownId = idByCode.get(code);
            Household household = null;
            if (knownId == null) {
                household = people.householdByCode(code);
                if (household != null) {
                    knownId = household.getId();
                    idByCode.put(code, knownId);
                }
            }
            if (knownId == null) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "Mã hộ",
                        "Mã hộ \"" + code + "\" không tồn tại hoặc chưa được nhập ở sheet Hộ."));
                continue;
            }
            if (fullName.isEmpty()) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "Họ tên", "Bắt buộc nhập họ tên."));
                continue;
            }
            if (birth == null) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "Ngày sinh",
                        "Ngày sinh phải theo dạng dd/MM/yyyy."));
                continue;
            }
            if (birth.isAfter(LocalDate.now())) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "Ngày sinh",
                        "Ngày sinh không được lớn hơn ngày hiện tại."));
                continue;
            }
            String genderValue = normalizeGender(gender, relation);
            if (genderValue == null) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "Giới tính",
                        "Giới tính phải là Nam hoặc Nữ."));
                continue;
            }
            if (!identity.isEmpty() && !identity.matches("\\d{12}")) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "CCCD",
                        "Số CCCD phải gồm đúng 12 chữ số."));
                continue;
            }
            if (!identity.isEmpty() && (!identitiesInFile.add(identity) || people.identityTaken(identity, null))) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "CCCD",
                        "Số CCCD đã tồn tại trong tệp hoặc trong hệ thống."));
                continue;
            }
            String statusValue = normalizeStatus(status, registration);
            String registrationValue = normalizeRegistration(registration, statusValue);

            Resident resident = new Resident();
            resident.setHouseholdId(knownId);
            resident.setFullName(fullName);
            resident.setIdentityNo(identity.isEmpty() ? null : identity);
            resident.setBirthDate(birth);
            resident.setPhone(phone.isEmpty() ? null : phone);
            resident.setStatus(statusValue);
            resident.setGender(genderValue);
            resident.setRegistrationType(registrationValue);
            try {
                long id = people.insertResident(resident);
                people.insertChange(id, PeopleService.CHANGE_ADD,
                        moveInByCode.getOrDefault(code, LocalDate.now()), "Nhập từ Excel");
                result.residentSaved++;
            } catch (RuntimeException ex) {
                result.errors.add(new RowError(SHEET_RESIDENT, excelRow, "CSDL",
                        "Không lưu được nhân khẩu: " + ex.getMessage()));
            }
        }
    }

    private String validateHousehold(String code, String apartment, String areaText,
                                     String owner, String area) {
        if (code.isEmpty() || apartment.isEmpty() || owner.isEmpty() || area.isEmpty()) {
            return "Thiếu dữ liệu bắt buộc: Mã hộ, Số căn hộ, Chủ hộ, Tổ dân phố.";
        }
        if (code.length() > 45 || apartment.length() > 45) {
            return "Mã hộ hoặc số căn hộ dài quá 45 ký tự.";
        }
        BigDecimal sqm;
        try {
            sqm = new BigDecimal(areaText.trim().replace(",", "."));
        } catch (NumberFormatException ex) {
            return "Diện tích phải là số, ví dụ 75.5.";
        }
        if (sqm.signum() <= 0) {
            return "Diện tích phải lớn hơn 0.";
        }
        return null;
    }

    // ------------------------------------------------------------------ chuẩn hóa giá trị

    static String normalizeStatus(String status, String registration) {
        if (status == null || status.isBlank()) {
            return PeopleService.STAYING;
        }
        String value = status.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("tạm vắng") || value.equals("tam vang")) {
            return PeopleService.TEMP_AWAY;
        }
        if (value.startsWith("đã chuyển") || value.startsWith("chuyển đi") || value.equals("da chuyen di")) {
            return PeopleService.MOVED_OUT;
        }
        return PeopleService.STAYING;
    }

    static String normalizeRegistration(String registration, String status) {
        if (registration != null && !registration.isBlank()) {
            String value = registration.trim().toLowerCase(Locale.ROOT);
            if (value.startsWith("tạm trú") || value.equals("tam tru")) {
                return PeopleService.REG_TEMPORARY;
            }
            return PeopleService.REG_PERMANENT;
        }
        return PeopleService.REG_PERMANENT;
    }

    static String normalizeGender(String gender, String relation) {
        if (gender == null || gender.isBlank()) {
            return null;
        }
        String value = gender.trim().toLowerCase(Locale.ROOT);
        if (value.startsWith("nam") || value.equals("m") || value.equals("male")) {
            return "Nam";
        }
        if (value.startsWith("nữ") || value.startsWith("nu") || value.equals("f") || value.equals("female")) {
            return "Nữ";
        }
        return null;
    }

    // ------------------------------------------------------------------ tệp mẫu

    public void writeTemplate(OutputStream out) throws IOException {
        try (XSSFWorkbook workbook = new XSSFWorkbook()) {
            Sheet ho = workbook.createSheet(SHEET_HOUSEHOLD);
            Row header = ho.createRow(0);
            for (int i = 0; i < HOUSEHOLD_HEADERS.length; i++) {
                header.createCell(i).setCellValue(HOUSEHOLD_HEADERS[i]);
                ho.setColumnWidth(i, 18 * 256);
            }
            addRow(ho, 1, new String[]{"HK-A1205", "P1205", "12", "75.5", "Phạm Tuấn Hiếu",
                    "0987654321", "Tổ dân phố số 2", "15/03/2024"});

            Sheet nk = workbook.createSheet(SHEET_RESIDENT);
            Row header2 = nk.createRow(0);
            for (int i = 0; i < RESIDENT_HEADERS.length; i++) {
                header2.createCell(i).setCellValue(RESIDENT_HEADERS[i]);
                nk.setColumnWidth(i, 18 * 256);
            }
            addRow(nk, 1, new String[]{"HK-A1205", "Phạm Tuấn Hiếu", "10/01/1985", "Nam",
                    "001085001234", "Chủ hộ", "Đang ở", "Thường trú", "0987654321"});
            addRow(nk, 2, new String[]{"HK-A1205", "Nguyễn Thị Kim Thoa", "20/08/1992", "Nữ",
                    "", "Vợ", "Đang ở", "Thường trú", "0903112233"});

            workbook.write(out);
        }
    }

    private void addRow(Sheet sheet, int index, String[] values) {
        Row row = sheet.createRow(index);
        for (int i = 0; i < values.length; i++) {
            row.createCell(i).setCellValue(values[i]);
        }
    }

    // ------------------------------------------------------------------ đọc ô

    private static final ThreadLocal<DataFormatter> FORMATTER =
            ThreadLocal.withInitial(() -> new DataFormatter(new Locale("vi", "VN")));

    static String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        String value = FORMATTER.get().formatCellValue(cell);
        return value == null ? "" : value.trim();
    }

    static LocalDate date(Cell cell) {
        if (cell == null) {
            return null;
        }
        if (cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
            return cell.getLocalDateTimeCellValue().toLocalDate();
        }
        if (cell.getCellType() == CellType.NUMERIC) {
            double serial = cell.getNumericCellValue();
            if (serial > 20000 && serial < 80000) {
                return DateUtil.getJavaDate(serial).toInstant()
                        .atZone(ZoneId.systemDefault()).toLocalDate();
            }
            return null;
        }
        String value = text(cell);
        if (value.isEmpty()) {
            return null;
        }
        LocalDate parsed = vn.bluemoon.web.Dates.parse(value);
        if (parsed != null) {
            return parsed;
        }
        try {
            return LocalDate.parse(value, java.time.format.DateTimeFormatter.ofPattern("d/M/yyyy"));
        } catch (RuntimeException ex) {
            return null;
        }
    }

    private static boolean isBlankRow(Row row) {
        for (int i = 0; i < row.getLastCellNum(); i++) {
            if (!text(row.getCell(i)).isEmpty()) {
                return false;
            }
        }
        return true;
    }
}
