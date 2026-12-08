@echo off
rem Полная сборка: фронтенд (Vite) складывается в static бэкенда, затем собирается один jar.
rem Требуется Node.js 18+ и JDK 21+.
chcp 65001 > nul
setlocal
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"
set "MVN=%~dp0..\mvnw.cmd"
if not exist "%MVN%" set "MVN=mvn"

echo.
echo 1 из 2: сборка интерфейса
pushd frontend
call npm install --no-audit --no-fund || (popd & pause & exit /b 1)
call npm run build || (popd & pause & exit /b 1)
popd

echo.
echo 2 из 2: сборка jar (тесты ядра расчёта идут автоматически)
call "%MVN%" -f backend\pom.xml package || (pause & exit /b 1)

echo.
echo Готово: backend\target\hockey-stats.jar
echo Запуск: start.bat
pause
