@echo off
rem CFERS - build everything and start a window or a scenario.
rem   run.bat            -> P2 resource catalog window (browser, editor, search)
rem   run.bat s3         -> Scenario S3 (Builder + maintenance closure)
rem   run.bat s4         -> Scenario S4 (Flyweight)
cd /d "%~dp0"
if not exist out mkdir out
setlocal enabledelayedexpansion
set FILES=
for /R cfers %%f in (*.java) do (
    set FILES=!FILES! "%%f"
)
javac --release 8 -Xlint:-options -d out %FILES%
if %ERRORLEVEL% NEQ 0 (
    echo Build failed
    pause
    exit /b 1
)
if /I "%1"=="s3" ( java -cp out cfers.demo.Scenarios s3 & goto :end )
if /I "%1"=="s4" ( java -cp out cfers.demo.Scenarios s4 & goto :end )
java -cp out cfers.gui.catalog.CatalogScreens
:end
endlocal
