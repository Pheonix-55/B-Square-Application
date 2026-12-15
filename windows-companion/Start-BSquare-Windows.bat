@echo off
title B Square and Associates - Windows App
color 0E
cd /d "%~dp0"

echo.
echo ================================================================
echo   B SQUARE AND ASSOCIATES - Tax ^& Management Services
echo   Launching Windows Connected App (Live Sync with Android)
echo ================================================================
echo.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Start-BSquare-Windows.ps1" %*
if %errorlevel% neq 0 (
    echo.
    echo [!] Unable to start B Square Windows App. Check messages above.
    pause
)
