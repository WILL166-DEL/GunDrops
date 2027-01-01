@echo off
setlocal
cd /d "%~dp0"
title GunDrops - build and test

rem Use a Java 25 JDK even if an older Java comes first on this PC.
for /d %%D in ("%ProgramFiles%\Eclipse Adoptium\jdk-25*") do set "JAVA_HOME=%%~fD"
if not defined JAVA_HOME goto nojava
if not exist "%JAVA_HOME%\bin\javac.exe" goto nojava
"%JAVA_HOME%\bin\javac.exe" -version 2>&1 | findstr /c:"javac 25" >nul || goto nojava

echo Building GunDrops. The first run downloads Gradle, Minecraft and Fabric, so it can take a while...
call gradlew.bat assemble > build-log.txt 2>&1
if errorlevel 1 goto failed

echo.
echo Build OK: build\libs\gundrops-2.5.0.jar
echo Starting a test copy of Minecraft with GunDrops and Point Blank...
call gradlew.bat runClient -Ppoint_blank=true > run-log.txt 2>&1
echo The game has closed. Its log is in run-log.txt
pause
exit /b 0

:nojava
echo Java 25 JDK not found. Install "Temurin 25 JDK" from https://adoptium.net and run this again.
pause
exit /b 1

:failed
type build-log.txt
echo.
echo The build failed. Send build-log.txt to Claude.
pause
exit /b 1
