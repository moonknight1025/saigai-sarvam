@echo off
REM Saigai — build the debug APK with the toolchain the project is verified against.
REM
REM Why this file exists: this machine's default `java` is JDK 25, and Gradle
REM 8.11.1 / AGP 8.7.3 cannot run on it (it fails with the unhelpful message
REM "What went wrong: 25.0.1"). This script points JAVA_HOME at JDK 17 for the
REM duration of the build only, so nothing else on your machine changes.
REM
REM Usage:  build-debug.bat            (debug APK)
REM         build-debug.bat clean      (wipe build output first, then build)
REM Set SAIGAI_JDK to a JDK 17 home before running.

setlocal

if not defined SAIGAI_JDK (
    echo ERROR: SAIGAI_JDK is not set.
    echo Set it to a JDK 17 home, e.g.:
    echo   set SAIGAI_JDK=C:\tools\jdk-17.0.21.1+2
    echo Gradle 8.11.1 / AGP 8.7.3 cannot run on JDK 21 or later.
    exit /b 1
)

set "JAVA_HOME=%SAIGAI_JDK%"

if not exist "%JAVA_HOME%\bin\java.exe" (
    echo ERROR: no JDK found at %JAVA_HOME%
    exit /b 1
)

cd /d "%~dp0"

if /i "%~1"=="clean" (
    call gradlew.bat :app:clean
    if errorlevel 1 exit /b 1
)

call gradlew.bat :app:assembleDebug
if errorlevel 1 (
    echo.
    echo BUILD FAILED - see the messages above.
    exit /b 1
)

echo.
echo BUILD OK
echo.
echo Install on an arm64 phone (this is the APK to use for the demo):
echo   %~dp0app\build\outputs\apk\debug\app-arm64-v8a-debug.apk
echo Emulator / x86_64 build:
echo   %~dp0app\build\outputs\apk\debug\app-x86_64-debug.apk
endlocal
