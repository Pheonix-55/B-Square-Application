@echo off
title Uninstall B Square Billing - Windows App
echo Removing B Square Billing shortcuts and installed files...
del /q "%USERPROFILE%\Desktop\B Square Billing.lnk" 2>nul
rmdir /s /q "%APPDATA%\Microsoft\Windows\Start Menu\Programs\B Square Billing" 2>nul
rmdir /s /q "%LOCALAPPDATA%\BSquareBilling" 2>nul
echo Done! Your cloud data in Firebase remains completely safe.
pause
