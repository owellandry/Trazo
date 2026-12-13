@echo off
setlocal EnableExtensions
cd /d "%~dp0"

set "ANDROID_HOME=%LOCALAPPDATA%\Android\Sdk"
set "ANDROID_SDK_ROOT=%ANDROID_HOME%"
set "PATH=%ANDROID_HOME%\platform-tools;%PATH%"

echo.
echo === Trazo: compilar e instalar en la tablet ===
echo.

where adb >nul 2>&1
if errorlevel 1 (
    echo No encuentro adb. Revisa que Android SDK este en:
    echo   %ANDROID_HOME%
    goto :fin
)

echo Dispositivos conectados:
adb devices -l
echo.

set "SERIAL="
for /f "tokens=1" %%A in ('adb devices -l ^| findstr /i "SM_X210 gta9pwifi"') do set "SERIAL=%%A"

if not defined SERIAL (
    echo No veo la tablet Samsung SM-X210.
    echo Conectala por USB, acepta la depuracion USB y vuelve a ejecutar este archivo.
    goto :fin
)

echo Tablet: %SERIAL%
set "ANDROID_SERIAL=%SERIAL%"

set "GRADLE="
if exist "%~dp0gradlew.bat" set "GRADLE=%~dp0gradlew.bat"

if not defined GRADLE (
    for /f "delims=" %%G in ('dir /b /s "%USERPROFILE%\.gradle\wrapper\dists\gradle-9.3.1-bin\gradle.bat" 2^>nul') do set "GRADLE=%%G"
)

if not defined GRADLE (
    for /f "delims=" %%G in ('where gradle.bat 2^>nul') do set "GRADLE=%%G"
)

if not defined GRADLE (
    echo No encuentro Gradle 9.3.1 ni gradlew.bat.
    goto :fin
)

echo Usando: %GRADLE%
echo.
call "%GRADLE%" :app:installDebug
if errorlevel 1 (
    echo.
    echo La compilacion o la instalacion fallo.
    goto :fin
)

echo.
echo Abriendo Trazo...
adb -s %SERIAL% shell am force-stop com.trazo.studio
adb -s %SERIAL% shell am start -n com.trazo.studio/com.trazo.MainActivity
echo.
echo Listo. Trazo quedo abierto en la tablet.

:fin
echo.
pause
endlocal
