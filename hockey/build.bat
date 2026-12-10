@echo off
rem ---------------------------------------------------------------------------
rem  Полная сборка: интерфейс (Vite) -> static бэкенда -> один jar.
rem
rem  Требуется только JDK 21+. Node.js нужен ЛИШЬ для пересборки интерфейса:
rem  собранная статика уже лежит в backend\src\main\resources\static, поэтому
rem  без Node.js скрипт берёт её как есть и собирает jar.
rem
rem  Maven ставить не нужно: используется mvnw.cmd из корня проекта, он сам
rem  скачивает Maven при первом запуске (нужен интернет).
rem
rem  Аргумент nopause — не останавливаться в конце (для вызова из start.bat).
rem ---------------------------------------------------------------------------
setlocal EnableDelayedExpansion
set "PATH=%SystemRoot%\system32;%SystemRoot%;%PATH%"
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"

set "MVN=%~dp0..\mvnw.cmd"
if exist "%MVN%" goto :mvn_ok
set "MVN=mvn"
echo NOTE: mvnw.cmd not found, using mvn from PATH.

:mvn_ok
set "STATIC=%~dp0backend\src\main\resources\static\index.html"

echo.
echo 1 из 2: интерфейс
where npm > nul 2>&1
if errorlevel 1 goto :no_npm

pushd frontend
call npm install --no-audit --no-fund
if errorlevel 1 goto :npm_fail
call npm run build
if errorlevel 1 goto :npm_fail
popd
goto :build_jar

:no_npm
if not exist "%STATIC%" goto :no_npm_no_static
echo   Node.js не найден - беру уже собранный интерфейс из static\.
goto :build_jar

:no_npm_no_static
echo ERROR: Node.js не найден, а собранной статики тоже нет:
echo   %STATIC%
echo Поставьте Node.js 18+ и повторите сборку.
goto :fail

:npm_fail
popd
echo ERROR: сборка интерфейса не удалась.
goto :fail

:build_jar
echo.
echo 2 из 2: сборка jar (тесты ядра расчёта идут автоматически)
call "%MVN%" -f backend\pom.xml package
if errorlevel 1 goto :fail

echo.
echo Готово: %~dp0backend\target\hockey-stats.jar
echo Запуск: start.bat  (или ..\start.bat из корня)
goto :done

:fail
if /i "%~1"=="nopause" exit /b 1
pause
exit /b 1

:done
if /i "%~1"=="nopause" exit /b 0
pause
exit /b 0