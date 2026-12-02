@echo off
setlocal
cd /d "%~dp0"
set "APP=CodeAtlas.jar"
if not exist "%APP%" set "APP=build\CodeAtlas.jar"
if not exist "%APP%" (
    echo CodeAtlas.jar fehlt. Erst java Build.java ausfuehren.
    pause
    exit /b 1
)
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" (
    "%JAVA_HOME%\bin\java.exe" -jar "%APP%"
    goto :finish
)
java -jar "%APP%"
:finish
set "RESULT=%ERRORLEVEL%"
if not "%RESULT%"=="0" pause
exit /b %RESULT%
