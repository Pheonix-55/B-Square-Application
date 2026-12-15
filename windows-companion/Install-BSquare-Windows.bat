@echo off
title Install B Square Billing - Windows App
color 0E
cd /d "%~dp0"

echo.
echo ================================================================
echo   Installing B Square and Associates - Windows Desktop App
echo   (Zero extra software required - works on Windows 10 ^& 11)
echo ================================================================
echo.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Install-BSquare-Windows.ps1"
if %errorlevel% neq 0 (
    echo.
    echo [!] Installation encountered an error. Check messages above.
    pause
)
