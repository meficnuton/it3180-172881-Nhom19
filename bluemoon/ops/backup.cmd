@echo off
setlocal
if "%~1"=="" (echo Can duong dan tep SQL moi. & exit /b 2)
if exist "%~1" (echo Tep dich da ton tai. & exit /b 2)
if not defined DB_NAME set "DB_NAME=bluemoon"
mysqldump --login-path=bluemoon-backup --single-transaction --no-tablespaces --set-gtid-purged=OFF --default-character-set=utf8mb4 --result-file="%~1.partial" "%DB_NAME%"
if errorlevel 1 (echo Sao luu that bai. & exit /b 1)
move /-Y "%~1.partial" "%~1" >nul
exit /b %errorlevel%
