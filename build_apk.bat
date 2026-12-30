@echo off
title VexelCut APK Builder (No Android Studio Needed)
echo Starting VexelCut automatic APK build...
echo.
powershell.exe -NoProfile -ExecutionPolicy Bypass -File "%~dp0build_apk.ps1" -AutoSetupSdk %*
set EXITCODE=%ERRORLEVEL%
echo.
if %EXITCODE% EQU 0 (
    echo Done! Your APK is ready in the "output" folder.
) else (
    echo Build stopped with error code %EXITCODE%. See details above.
)
pause
exit /b %EXITCODE%
