@echo off
setlocal
title Install Microsoft Office
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "C:\ProgramData\NativeNT\Office\install.ps1"
echo.
pause
