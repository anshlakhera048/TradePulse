@echo off
echo ============================================
echo  TradePulse - Development Setup
echo ============================================
echo.

echo [1/3] Starting backend (Spring Boot)...
cd /d "%~dp0backend"
start "TradePulse Backend" cmd /c "mvnw.cmd spring-boot:run"

echo [2/3] Installing frontend dependencies...
cd /d "%~dp0frontend"
call npm install

echo [3/3] Starting frontend (Angular)...
start "TradePulse Frontend" cmd /c "npm start"

echo.
echo ============================================
echo  Backend:  http://localhost:8080
echo  Frontend: http://localhost:4200
echo  H2 Console: http://localhost:8080/h2-console
echo ============================================
pause
