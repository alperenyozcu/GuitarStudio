@echo off
rem Starts GuitarStudio. (The "GuitarStudio" shortcut does the same without the short cmd window.)
rem  -Djava.library.path=lib  : where jasiohost64.dll (the ASIO bridge) lives
rem  -XX:+UseZGC              : garbage collector with sub-millisecond pauses, so audio does not crackle
setlocal
cd /d "%~dp0"
if not exist out\guitarstudio\Main.class call build.bat || exit /b 1
start "" javaw -XX:+UseZGC -Xmx2g -Djava.library.path=lib -cp "out;lib\JAsioHost.jar;lib\jna.jar;lib\jna-platform.jar" guitarstudio.Main
