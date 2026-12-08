@echo off
rem Запуск сервера хоккейной статистики вручную (окно консоли остаётся открытым).
rem Требуется JDK 21+ и запущенный MySQL с базой hockey_stats.
chcp 65001 > nul
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"

set "JAR=backend\target\hockey-stats.jar"
if not exist "%JAR%" (
    echo Не найден %JAR%
    echo Сначала соберите проект: mvnw -f backend\pom.xml package
    pause
    exit /b 1
)

echo Запуск на http://localhost:8080
echo Остановить: Ctrl+C
echo.
"%JAVA_HOME%\bin\java.exe" -jar "%JAR%"
pause
