@echo off
setlocal EnableDelayedExpansion
cd /d "%~dp0.."

echo ==============================================================
echo  BLUEMOON v1.0 - SCRIPT KIEM THU TU DONG TREN WINDOWS (CMD)
echo ==============================================================
echo Luu y: Script nay tao va dung CSDL thu nghiem rieng (bluemoon_test),
echo KHONG cham vao CSDL van hanh (bluemoon).
echo.

where java >nul 2>&1 || (echo [LOI] Khong tim thay java (can JDK 17) trong PATH. & exit /b 1)
where mvn  >nul 2>&1 || (echo [LOI] Khong tim thay mvn (can Maven 3.9) trong PATH. & exit /b 1)
where mysql >nul 2>&1 || (echo [LOI] Khong tim thay mysql (can MySQL 8.x) trong PATH. & exit /b 1)
where python >nul 2>&1 || (echo [LOI] Khong tim thay python trong PATH. & exit /b 1)

if not defined MYSQL_ROOT_PASSWORD (
    echo [LOI] Hay dat bien moi truong truoc khi chay:
    echo   set "MYSQL_ROOT_PASSWORD=<mat_khau_root_MySQL>"
    echo   set "DB_PASSWORD=<mat_khau_user_bluemoon>"
    echo   set "TEST_ADMIN_PASSWORD=<mat_khau_admin_12_ky_tu_tro_len>"
    echo   set "TEST_CASHIER_PASSWORD=<mat_khau_manh_cash_demo>"
    echo   set "TEST_LEADER_PASSWORD=<mat_khau_manh_lead_demo>"
    exit /b 2
)
if not defined DB_PASSWORD (echo [LOI] Thieu bien DB_PASSWORD. & exit /b 2)
if not defined TEST_ADMIN_PASSWORD (echo [LOI] Thieu bien TEST_ADMIN_PASSWORD. & exit /b 2)
if not defined TEST_CASHIER_PASSWORD (echo [LOI] Thieu bien TEST_CASHIER_PASSWORD. & exit /b 2)
if not defined TEST_LEADER_PASSWORD (echo [LOI] Thieu bien TEST_LEADER_PASSWORD. & exit /b 2)

echo [1/5] Chay Maven clean test package (45 JUnit tests)...
call mvn clean test package > verify-maven.log 2>&1
if errorlevel 1 (
    echo [THAT BAI] Maven build/test that bai! Xem chi tiet tai verify-maven.log
    exit /b 1
)
echo [DAT] Maven clean test package thanh cong (chi tiet: verify-maven.log)

echo [2/5] Khoi tao CSDL thu nghiem rieng bluemoon_test va nap database\bluemoon.sql...
mysql -u root -p"%MYSQL_ROOT_PASSWORD%" -e "DROP DATABASE IF EXISTS bluemoon_test; CREATE DATABASE bluemoon_test CHARACTER SET utf8mb4; CREATE USER IF NOT EXISTS 'bluemoon'@'127.0.0.1' IDENTIFIED BY '%DB_PASSWORD%'; GRANT SELECT, INSERT, UPDATE, DELETE ON bluemoon_test.* TO 'bluemoon'@'127.0.0.1'; FLUSH PRIVILEGES;"
if errorlevel 1 (echo [LOI] Khong tao duoc CSDL bluemoon_test. & exit /b 1)
mysql -u root -p"%MYSQL_ROOT_PASSWORD%" --default-character-set=utf8mb4 bluemoon_test < database\bluemoon.sql
if errorlevel 1 (echo [LOI] Khong nap duoc database\bluemoon.sql. & exit /b 1)
echo [DAT] Da khoi tao sach bluemoon_test.

echo [3/5] Khoi dong ung dung thu nghiem tren cong 18080...
set "DB_URL=jdbc:mysql://127.0.0.1:3306/bluemoon_test?serverTimezone=Asia/Ho_Chi_Minh&characterEncoding=UTF-8"
set "DB_USER=bluemoon"
set "APP_PORT=18080"
set "BLUEMOON_ADMIN_PASSWORD=%TEST_ADMIN_PASSWORD%"
set "TEST_URL=http://127.0.0.1:18080"
start "BlueMoonTestServer" /B java -jar target\bluemoon-1.0.0.jar > verify-server.log 2>&1

echo Dang cho may chu khoi dong (toi da 45 giay)...
powershell -NoProfile -Command "$ok=$false; for($i=0;$i -lt 45;$i++){ try{ $r=Invoke-WebRequest -UseBasicParsing -Uri 'http://127.0.0.1:18080/login' -TimeoutSec 2; if($r.StatusCode -eq 200){ $ok=$true; break } } catch {}; Start-Sleep -Seconds 1 }; if(-not $ok){ Write-Host '[LOI] Het 45 giay van khong ket noi duoc http://127.0.0.1:18080/login'; exit 1 }; Start-Sleep -Seconds 2; Write-Host 'May chu da san sang!'"
if errorlevel 1 (echo [LOI] May chu khong khoi dong duoc! Xem verify-server.log & goto :cleanup_fail)

echo [4/5] Tao tai khoan cash_demo, lead_demo va chay tests\people_acceptance.py + tests\acceptance.py...
python -c "import os,requests; from bs4 import BeautifulSoup; b=os.environ['TEST_URL']; s=requests.Session(); g=lambda p: s.get(b+p,timeout=10); tok=lambda r: BeautifulSoup(r.text,'html.parser').select_one('[name=_csrf]')['value']; r=s.post(b+'/login',data={'username':'admin','password':os.environ['TEST_ADMIN_PASSWORD'],'_csrf':tok(g('/login'))}); assert r.url.endswith('/home'); t=tok(r); r1=s.post(b+'/accounts',data={'username':'cash_demo','fullName':'Thu quy Demo','role':'CASHIER','password':os.environ['TEST_CASHIER_PASSWORD'],'_csrf':t}); assert r1.status_code==200; r2=s.post(b+'/accounts',data={'username':'lead_demo','fullName':'To truong Demo','role':'LEADER','area':'Tổ 1','password':os.environ['TEST_LEADER_PASSWORD'],'_csrf':tok(r1)}); assert r2.status_code==200; print('Seeded cash_demo & lead_demo OK')"
if errorlevel 1 (echo [LOI] Khong tao duoc tai khoan demo. & goto :cleanup_fail)

python tests\people_acceptance.py
if errorlevel 1 (echo [THAT BAI] people_acceptance.py co ca loi! & goto :cleanup_fail)

python tests\acceptance.py
if errorlevel 1 (echo [THAT BAI] acceptance.py co ca loi! & goto :cleanup_fail)

echo [5/5] Hoan tat! Dang dung may chu thu nghiem...
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":18080 " ^| findstr "LISTENING"') do taskkill /PID %%a /F >nul 2>&1
echo ==============================================================
echo  TAT CA KIEM THU TU DONG DA CHAY XONG!
echo  Ket qua luu tai: verify-maven.log, ket-qua-ho.json, ket-qua-http.json
echo ==============================================================
exit /b 0

:cleanup_fail
for /f "tokens=5" %%a in ('netstat -ano ^| findstr ":18080 " ^| findstr "LISTENING"') do taskkill /PID %%a /F >nul 2>&1
echo Xem log chi tiet tai verify-server.log, verify-maven.log, ket-qua-ho.json, ket-qua-http.json
exit /b 1
