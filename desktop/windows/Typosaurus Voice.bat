@echo off
rem Starts Typosaurus Voice without a console window.
rem Keep this file in the same folder as typosaurus-voice.jar and double-click it.
where javaw >nul 2>nul
if errorlevel 1 (
  echo Typosaurus Voice needs Java 17 or newer, which was not found.
  echo Opening the download page. Install "Temurin 17" (or newer), then double-click this file again.
  start "" "https://adoptium.net/temurin/releases/?version=17&os=windows"
  pause
  exit /b 1
)
if not exist "%~dp0typosaurus-voice.jar" (
  echo typosaurus-voice.jar was not found next to this file.
  echo If the download is called typosaurus-voice.jar.zip, rename it to typosaurus-voice.jar.
  pause
  exit /b 1
)
start "" javaw -jar "%~dp0typosaurus-voice.jar"
