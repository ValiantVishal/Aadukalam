@echo off
where mvn >nul 2>&1
if %ERRORLEVEL% EQU 0 (
    mvn %*
) else if exist "%USERPROFILE%\.maven\apache-maven-3.9.9\bin\mvn.cmd" (
    "%USERPROFILE%\.maven\apache-maven-3.9.9\bin\mvn.cmd" %*
) else (
    call "%~dp0mvnw.cmd" %*
)
