@echo off
setlocal
cd /d "%~dp0"

echo === FLOWSTATE build ===

if not exist "gradle\wrapper\gradle-wrapper.properties" (
  if exist "gradle\wrapper\gradle-wrapper.properties.txt" (
    copy /Y "gradle\wrapper\gradle-wrapper.properties.txt" "gradle\wrapper\gradle-wrapper.properties" >nul
    echo [prep] copied gradle-wrapper.properties
  )
)

set NEED_BOOTSTRAP=0
if not exist "gradle\wrapper\gradle-wrapper.jar" set NEED_BOOTSTRAP=1
if not exist "D:\Android\sdk\platforms\android-35" set NEED_BOOTSTRAP=1
if not exist "D:\Android\sdk" set NEED_BOOTSTRAP=1

if "%NEED_BOOTSTRAP%"=="1" (
  echo [1/2] bootstrap wrapper + SDK ...
  powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0bootstrap.ps1"
  if errorlevel 1 (
    echo bootstrap failed
    exit /b 1
  )
) else (
  echo [1/2] wrapper + SDK already present
)

if not exist "D:\Android\sdk\platforms\android-35" (
  echo SDK still missing after bootstrap. Run:
  echo   powershell -ExecutionPolicy Bypass -File setup-sdk.ps1
  exit /b 1
)

echo [2/2] assembleDebug ...
call "%~dp0gradlew.bat" assembleDebug
if errorlevel 1 (
  echo build failed
  exit /b 1
)

echo.
echo APK: app\build\outputs\apk\debug\app-debug.apk
echo Install: adb install -r app\build\outputs\apk\debug\app-debug.apk
endlocal
