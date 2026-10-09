@echo off
cd /d "%~dp0"
if not exist "target\DZ KnooB.jar" (
  echo Compile primeiro: mvn package
  pause
  exit /b 1
)
start "" javaw -jar "target\DZ KnooB.jar"
