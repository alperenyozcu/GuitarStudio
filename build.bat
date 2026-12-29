@echo off
rem Compiles GuitarStudio into the "out" folder (needs JDK 17 or newer).
setlocal
cd /d "%~dp0"

if exist out rmdir /s /q out
mkdir out

dir /s /b src\*.java > out\sources.txt
javac -encoding UTF-8 -d out -cp "lib\JAsioHost.jar;lib\jna.jar;lib\jna-platform.jar" @out\sources.txt
if errorlevel 1 (
    echo.
    echo Derleme basarisiz.
    exit /b 1
)
del out\sources.txt
rem the English texts (src\guitarstudio\i18n\en.txt) go next to the classes
copy /y src\guitarstudio\i18n\*.txt out\guitarstudio\i18n\ >nul
if not exist out\guitarstudio\help mkdir out\guitarstudio\help
copy /y src\guitarstudio\help\*.html out\guitarstudio\help\ >nul

rem the logo as an .ico and a "GuitarStudio" shortcut that starts without a console window
java -Djava.awt.headless=true -cp "out;lib\JAsioHost.jar;lib\jna.jar;lib\jna-platform.jar" guitarstudio.ui.IconFile GuitarStudio.ico >nul 2>&1
if not exist GuitarStudio.lnk powershell -NoProfile -ExecutionPolicy Bypass -File make-shortcut.ps1 >nul 2>&1
echo.
echo Derlendi. Baslatmak icin GuitarStudio kisayoluna (ya da run.bat) cift tikla.
