@echo off
setlocal
pushd "%~dp0"
if errorlevel 1 goto failed

set "CS202_LAUNCH_JAR=target\electronics-benchmark-1.0.0.jar"
if not exist "%CS202_LAUNCH_JAR%" set "CS202_LAUNCH_JAR=electronics-benchmark-1.0.0.jar"
if not exist "%CS202_LAUNCH_JAR%" (
    echo Extract the submission ZIP first, or run mvn package in a source checkout.
    goto failed
)

set "CS202_JAVA_EXE="
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "CS202_JAVA_EXE=%JAVA_HOME%\bin\java.exe"
if not defined CS202_JAVA_EXE for /f "delims=" %%J in ('where java.exe 2^>nul') do if not defined CS202_JAVA_EXE set "CS202_JAVA_EXE=%%J"
if not defined CS202_JAVA_EXE for /d %%J in ("%USERPROFILE%\.jdks\*" "%ProgramFiles%\Java\*" "%ProgramFiles%\Microsoft\jdk-*" "%ProgramFiles%\Eclipse Adoptium\*") do (
    if not defined CS202_JAVA_EXE if exist "%%~fJ\bin\java.exe" set "CS202_JAVA_EXE=%%~fJ\bin\java.exe"
)
if not defined CS202_JAVA_EXE (
    echo Install Java 17 or newer and add it to PATH or set JAVA_HOME.
    goto failed
)

"%CS202_JAVA_EXE%" -cp "%CS202_LAUNCH_JAR%" cs202.LocalLauncher "%CS202_LAUNCH_JAR%" "%~1"
if errorlevel 1 goto failed
popd
exit /b 0

:failed
echo.
echo See README.md for the requirements and manual startup steps.
pause
exit /b 1
