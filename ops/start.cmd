@echo off
setlocal
cd /d "%~dp0.."
if not defined DB_PASSWORD (echo Thieu bien DB_PASSWORD. & exit /b 2)
if not exist target\bluemoon-1.0.0.jar (call mvn clean package || exit /b 1)
java -jar target\bluemoon-1.0.0.jar
