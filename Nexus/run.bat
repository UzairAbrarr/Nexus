@echo off
REM Builds (skipping tests for speed) and starts NEXUS with assertions enabled. Open http://localhost:8080
cd /d "%~dp0"
call mvn -q -DskipTests package
if errorlevel 1 exit /b 1
java -ea -jar target\nexus.jar %*
