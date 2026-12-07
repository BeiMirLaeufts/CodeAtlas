@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
set "APP=CodeAtlas.jar"
if not exist "%APP%" set "APP=build\CodeAtlas.jar"
if not exist "%APP%" (
    echo FEHLER: CodeAtlas.jar fehlt.
    echo Bitte zuerst "java Build.java" ausfuehren oder das fertige ZIP-Paket verwenden.
    pause
    exit /b 1
)

set "JAVA=java"
if defined JAVA_HOME if exist "%JAVA_HOME%\bin\java.exe" set "JAVA=%JAVA_HOME%\bin\java.exe"

"%JAVA%" -version >nul 2>&1
if errorlevel 1 (
    echo FEHLER: Es wurde kein Java gefunden.
    echo CodeAtlas braucht ein vollstaendiges JDK 21 oder neuer ^(nicht nur eine JRE^).
    echo Download z. B. von https://adoptium.net ^(Temurin 21, Windows: .msi^).
    pause
    exit /b 1
)

set "VERSION=0"
for /f "tokens=3" %%v in ('"%JAVA%" -version 2^>^&1 ^| findstr /i "version"') do (
    if "!VERSION!"=="0" (
        set "RAW=%%~v"
        for /f "delims=.-+_" %%m in ("!RAW!") do set "VERSION=%%m"
    )
)
set /a VERSIONNUM=VERSION 2>nul
if !VERSIONNUM! LSS 21 (
    echo FEHLER: Gefunden wurde Java !VERSION!.
    echo CodeAtlas braucht JDK 21 oder neuer.
    echo Bitte ein aktuelles JDK installieren ^(z. B. Temurin 21 von https://adoptium.net^).
    pause
    exit /b 1
)

for %%m in (jdk.compiler jdk.jdi) do (
    "%JAVA%" --list-modules 2>nul | findstr /b /c:"%%m" >nul
    if errorlevel 1 (
        echo FEHLER: Dieses Java ist unvollstaendig ^(Modul %%m fehlt^).
        echo Vermutlich ist nur eine JRE installiert. CodeAtlas braucht ein vollstaendiges JDK 21.
        echo Bitte das JDK installieren ^(z. B. Temurin 21 von https://adoptium.net^).
        pause
        exit /b 1
    )
)

"%JAVA%" -jar "%APP%"
set "RESULT=%ERRORLEVEL%"
if not "%RESULT%"=="0" pause
exit /b %RESULT%
