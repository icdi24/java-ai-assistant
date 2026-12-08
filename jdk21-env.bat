@echo off
REM ============================================================================
REM  java-ai-assistant - switch this shell to JDK 21
REM
REM  Why: the project (pom.xml) targets Java 21, while this machine's default
REM       JAVA_HOME may point to JDK 24. Lombok 1.18.30 does NOT support JDK 22+.
REM ============================================================================

set "JAVA_HOME=C:\Users\24587\.jdks\jdk-21.0.12.1+1"
set "PATH=%JAVA_HOME%\bin;%PATH%"

echo ============================================================
echo   JAVA_HOME = %JAVA_HOME%
echo ============================================================
java -version
echo.
echo This shell now uses JDK 21. Run mvn / java here.
echo.
cmd /k
