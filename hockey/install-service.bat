@echo off
rem Установка сервера в автозапуск Windows через Планировщик заданий.
rem Задание стартует при входе пользователя, окно консоли скрыто.
rem Удаление: schtasks /Delete /TN "HockeyStats" /F
chcp 65001 > nul
cd /d "%~dp0"

set "JAR=%CD%\backend\target\hockey-stats.jar"
if not exist "%JAR%" (
    echo Не найден %JAR%
    echo Сначала соберите проект: mvnw -f backend\pom.xml package
    pause
    exit /b 1
)

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"
set "JAVA=%JAVA_HOME%\bin\javaw.exe"
if not exist "%JAVA%" set "JAVA=javaw.exe"

rem /RL HIGHEST не нужен: сервер слушает порт 8080 и пишет только в свою базу.
schtasks /Create /TN "HockeyStats" /TR "\"%JAVA%\" -jar \"%JAR%\"" /SC ONLOGON /RL LIMITED /F
if errorlevel 1 (
    echo Не удалось создать задание. Запустите файл от имени администратора.
    pause
    exit /b 1
)

echo.
echo Готово. Сервер будет стартовать при входе в Windows.
echo Проверить сейчас:  schtasks /Run /TN "HockeyStats"
echo Остановить:        schtasks /End /TN "HockeyStats"
echo Удалить автозапуск: schtasks /Delete /TN "HockeyStats" /F
pause
