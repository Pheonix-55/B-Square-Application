@echo off
title Update B Square Billing - Windows App
color 0E
cd /d "%~dp0"

echo.
echo ================================================================
echo   B SQUARE AND ASSOCIATES - One-Touch Windows Updater
echo   Checking for latest synced Android + Windows release...
echo ================================================================
echo.

powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0Update-BSquare-Windows.ps1" -ApplyFromConfig %*
if %errorlevel% neq 0 (
    echo.
    echo [!] Update check did not complete. See details above.
    pause
)
