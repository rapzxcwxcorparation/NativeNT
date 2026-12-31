@echo off
setlocal
title Speed Up Windows
if not defined ProgramData set "ProgramData=C:\ProgramData"
set "SCRIPT=%ProgramData%\NativeNT\speedup.ps1"
if not exist "%SCRIPT%" (
  echo The speed-up script is missing. Install NativeNT's Windows files again.
  pause
  exit /b 1
)
set "PS=%SystemRoot%\System32\WindowsPowerShell\v1.0\powershell.exe"
if not exist "%PS%" set "PS=powershell.exe"
"%PS%" -NoProfile -ExecutionPolicy Bypass -File "%SCRIPT%"
if errorlevel 1 (
  echo.
  echo The script reported an error. Some changes may still have been applied.
) else (
  echo.
  echo Applied. Windows is lighter now.
)
echo.
pause
