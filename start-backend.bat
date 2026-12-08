@echo off
setlocal enabledelayedexpansion

REM Switch to JDK 21
set "JAVA_HOME=C:\Users\24587\.jdks\jdk-21.0.12.1+1"
set "PATH=%JAVA_HOME%\bin;%PATH%"

REM Load .env if present
if exist "%~dp0.env" (
    for /f "usebackq tokens=1,* delims==" %%A in ("%~dp0.env") do (
        set "line=%%A"
        if not "!line!"=="" if not "!line:~0,1!"=="#" (
            set "%%A=%%B"
        )
    )
)

cd /d "%~dp0"
echo [start-backend] Installing common-api module with JDK 21...
call mvn -pl common-api -am -DskipTests install -q
if errorlevel 1 (
    echo [start-backend] Failed to build common-api!
    pause
    exit /b 1
)

echo [start-backend] Starting assistant-service on port 8080 with JDK 21...
call mvn -pl assistant-service spring-boot:run
if errorlevel 1 (
    echo [start-backend] assistant-service exited with error.
    pause
    exit /b 1
)
endlocal
