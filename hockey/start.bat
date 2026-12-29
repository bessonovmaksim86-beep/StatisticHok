@echo off
rem Запуск сервера хоккейной статистики вручную (окно консоли остаётся открытым).
rem Нужен JDK 21+ и запущенный MySQL; jar при отсутствии собирается сам.
chcp 65001 > nul
setlocal EnableDelayedExpansion
set "PATH=%SystemRoot%\system32;%SystemRoot%;%PATH%"
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-21"
set "JAR=backend\target\hockey-stats.jar"

if exist "%JAR%" goto :jar_ok
echo Jar not found - building it first...
call "%~dp0build.bat" nopause
if exist "%JAR%" goto :jar_ok
echo Не удалось собрать %JAR%
pause
exit /b 1

:jar_ok
echo Запуск на http://localhost:8082
echo Остановить: Ctrl+C
echo.
if exist "%JAVA_HOME%\bin\java.exe" goto :by_home
for /d %%D in ("%ProgramFiles%\Java\jdk-21*") do if exist "%%D\bin\java.exe" set "JAVA_HOME=%%D"
:by_home
"%JAVA_HOME%\bin\java.exe" -jar "%JAR%"
pause