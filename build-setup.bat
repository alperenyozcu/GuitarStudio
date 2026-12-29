@echo off
rem Makes the setup program (dist\GuitarStudio-Setup-x.y.z.exe). Another version: build-setup.bat 1.1.0
setlocal
cd /d "%~dp0"
set VER=%~1
if "%VER%"=="" set VER=1.0.0
powershell -NoProfile -ExecutionPolicy Bypass -File installer\build.ps1 -Version %VER%
if errorlevel 1 echo Kurulum dosyasi olusturulamadi.
