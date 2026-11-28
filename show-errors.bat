@echo off
cd /d "%~dp0"
echo === compileDebugKotlin ===
call gradlew.bat :app:compileDebugKotlin --console=plain > compile-log.txt 2>&1
echo.
echo --- error lines ---
findstr /N /I /C:"e: " /C:"error:" /C:"Unresolved" /C:"Expecting" /C:"None of the following" /C:"FAILED" /C:"e: file" /C:"Compiler" compile-log.txt
echo.
echo Full log written to: D:\AI\jumptool\compile-log.txt
echo Please paste the "error lines" section (or the whole compile-log.txt if empty).
