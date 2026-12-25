# BlueMoon v1.0 – Ứng dụng nội bộ quản lý cư dân và thu phí

Java 17, Maven 3.9, Spring Boot 3.5.8, Thymeleaf và MySQL 8.4 (InnoDB). Không cần Node.js. Thực hiện trên máy thử với dữ liệu giả. Không để mật khẩu thật trong mã nguồn, ZIP hoặc ảnh.

## Lần đầu (Windows, Command Prompt hoặc PowerShell)

1. Cài **JDK 17**, **Maven 3.9+** và **MySQL Server 8.4** (hoặc 8.0.16+), thêm `java`, `mvn`, `mysql` vào `PATH`. Kiểm tra `java -version`, `mvn -v`, `mysql --version`. Giải nén và mở cửa sổ dòng lệnh tại thư mục chứa `pom.xml`.
2. Đăng nhập MySQL bằng tài khoản quản trị của máy: `mysql -u root -p`. Tạo CSDL **trống** và tài khoản ứng dụng (thay chuỗi minh họa bằng mật khẩu riêng):

```sql
CREATE DATABASE bluemoon CHARACTER SET utf8mb4;
CREATE USER 'bluemoon'@'127.0.0.1' IDENTIFIED BY 'THAY_BANG_MAT_KHAU_RIENG';
GRANT SELECT, INSERT, UPDATE, DELETE ON bluemoon.* TO 'bluemoon'@'127.0.0.1';
FLUSH PRIVILEGES;
```

3. Nạp schema bằng tài khoản có quyền tạo bảng:
   - **Trên Windows Command Prompt (`cmd`)**:
     ```cmd
     mysql -u root -p --default-character-set=utf8mb4 bluemoon < database\bluemoon.sql
     ```
   - **Trên Windows PowerShell** (không dùng `<` trực tiếp):
     ```powershell
     cmd /c "mysql -u root -p --default-character-set=utf8mb4 bluemoon < database\bluemoon.sql"
     ```
   Script không xóa bảng cũ. Có hai hộ mẫu (`A101` Tổ 1 – 60 m², `B202` Tổ 2 – 75 m²) và hai khoản mẫu (`Phí dịch vụ`, `Quỹ tự nguyện`); chưa có đợt, biên lai hay tài khoản.
4. Trong cùng cửa sổ CMD, đặt biến môi trường:
   ```cmd
   set "DB_PASSWORD=mat_khau_MySQL_da_chon"
   set "BLUEMOON_ADMIN_PASSWORD=mat_khau_quan_tri_rieng_12_ky_tu"
   ```
   - `BLUEMOON_ADMIN_PASSWORD` bắt buộc tối thiểu **12 ký tự** ở lần khởi động đầu tiên (khi bảng `app_user` còn trống, ứng dụng tự tạo `admin` lưu băm BCrypt; sau lần đầu có thể bỏ biến này).
   - Mặc định DB ở `127.0.0.1:3306/bluemoon` và web ở `127.0.0.1:8080`. Khi đổi cổng/CSDL dùng `DB_URL`, `DB_USER`, `APP_PORT`.
5. Biên dịch, kiểm thử đơn vị và khởi chạy:
   ```cmd
   mvn clean test package
   java -jar target\bluemoon-1.0.0.jar
   ```
   (hoặc chạy nhanh bằng `ops\start.cmd`). Mở `http://127.0.0.1:8080/login`. Dừng bằng `Ctrl+C`.
6. Dùng `admin` vào `/accounts` cấp tài khoản demo (mật khẩu mới bắt buộc 8–64 ký tự gồm **chữ hoa, chữ thường, chữ số và ký tự đặc biệt**, ví dụ `CashDemo@2026!`):
   - Thủ quỹ: `cash_demo` (vai trò `CASHIER`) — vai trò ghi thu tại quầy.
   - Tổ trưởng Tổ 1: `lead_demo` (vai trò `LEADER`, gán `Tổ 1`).

## Demo tiêu chuẩn (Căn hộ A101)

1. Mở khoản **Phí dịch vụ** (10.000 đ/m²) và **Quỹ tự nguyện** (0 đ) → mở kỳ mới bắt đầu hôm nay (`A101` 60 m² → phải thu `600.000đ`, quỹ `0đ`).
2. Đăng nhập Thủ quỹ `cash_demo`, chọn `A101`, thu gộp `200000` Phí DV + `25000` Quỹ → lập 1 biên lai A5 `225.000đ`, còn nợ `400.000đ` (`Đóng một phần`).
3. Thử nộp vượt `500000` hoặc gửi lặp cùng mã giao dịch → bị chặn (HTTP 400).
4. Hủy biên lai với lý do ≥ 5 ký tự → giữ nguyên dấu vết `ĐÃ HỦY`, công nợ quay về `600.000đ`.
5. Đăng nhập Tổ trưởng Tổ 1 `lead_demo` → mở báo cáo **Tiến độ đóng phí (`view=progress`)**, thử sửa URL `?area=Tổ 2` rồi xuất Excel/PDF → `AccessService.enforceArea()` ép lọc Tổ 1, chỉ thấy `A101`, không lộ `B202` (Tổ 2).

## Kiểm thử tự động và vận hành

- **Chạy nhanh toàn bộ kiểm thử trên CSDL thử nghiệm riêng `bluemoon_test`**: dùng `ops\verify_all.cmd` (tự chạy `mvn clean test package`, dựng DB riêng `bluemoon_test`, khởi động cổng `18080`, chạy đủ `tests/people_acceptance.py` và `tests/acceptance.py`).
- **Chạy thủ công**: `mvn test` chạy 45 ca JUnit. Với kiểm thử HTTP (`tests/acceptance.py` và `tests/people_acceptance.py`), cài Python + `pip install requests beautifulsoup4 openpyxl pymupdf`, tạo `cash_demo` & `lead_demo` (Tổ 1), đặt `TEST_URL`, `TEST_ADMIN_PASSWORD`, `TEST_CASHIER_PASSWORD`, `TEST_LEADER_PASSWORD` rồi chạy `python tests/people_acceptance.py` và `python tests/acceptance.py` **trên DB thử nghiệm sạch**.
- **Sao lưu & Khôi phục**: thiết lập `mysql_config_editor set --login-path=bluemoon-backup --host=127.0.0.1 --user=TEN_NGUOI_SAO_LUU --password`, rồi chạy `ops\backup.cmd D:\backup\bluemoon-YYYYMMDD.sql` (có thể đặt thêm `set DB_NAME=...` nếu khác `bluemoon`). Khôi phục thử **vào CSDL trống khác** rồi đối chiếu số hộ, biên lai và tổng thu.
