@echo off
rem ---------------------------------------------------------------------------
rem  Maven wrapper: качает Maven из .mvn/wrapper/maven-wrapper.properties и
rem  запускает его. Нужен, когда на машине нет установленного Maven.
rem
rem  Написан заново вместо официального mvnw.cmd по двум причинам:
rem    - официальный зовёт powershell (для скачивания jar и проверки суммы),
rem      а его может не быть в PATH; здесь вместо него certutil из system32;
rem    - официальный использует блоки "if (...)", которые cmd закрывает раньше
rem      времени, когда путь проекта содержит скобки (demo1(15.01.2026)).
rem      Здесь только GOTO и CALL, без скобочных блоков.
rem
rem  Требуется JDK 21+ (ищется в JAVA_HOME, PATH и C:\Program Files\Java).
rem  Запуск:  mvnw.cmd -f hockey\backend\pom.xml package
rem ---------------------------------------------------------------------------
setlocal EnableDelayedExpansion
set "PATH=%SystemRoot%\system32;%SystemRoot%;%PATH%"

set "BASE=%~dp0"
set "PROPS=%BASE%.mvn\wrapper\maven-wrapper.properties"
set "JAR=%BASE%.mvn\wrapper\maven-wrapper.jar"

if not exist "%PROPS%" goto :noprobs
if not exist "%JAR%" goto :getjar
goto :havejar

:getjar
echo Maven wrapper jar not found, downloading...
set "WURL="
for /f "usebackq tokens=1,* delims==" %%A in ("%PROPS%") do if "%%A"=="wrapperUrl" set "WURL=%%B"
if not defined WURL set "WURL=https://repo.maven.apache.org/maven2/org/apache/maven/wrapper/maven-wrapper/3.3.2/maven-wrapper-3.3.2.jar"
certutil -urlcache -split -f "%WURL%" "%JAR%" > nul 2>&1
if exist "%JAR%" goto :havejar
echo ERROR: could not download %WURL%
echo Download it by hand into:  %JAR%
pause
exit /b 1

:havejar
rem --- ищем JDK 21+: сначала 21, потом любая версия новее ---
set "JAVA="
set "VERFILE=%TEMP%\hockey_mvnw_java.txt"
if defined JAVA_HOME call :try_java "%JAVA_HOME%\bin\java.exe"
if defined JAVA goto :run
for /d %%D in ("%ProgramFiles%\Java\jdk-21*") do call :try_java "%%D\bin\java.exe"
if defined JAVA goto :run
for /d %%D in ("%USERPROFILE%\.jdks\*21*") do call :try_java "%%D\bin\java.exe"
if defined JAVA goto :run
for /d %%D in ("%ProgramFiles%\Java\*") do call :try_java "%%D\bin\java.exe"
if defined JAVA goto :run
for /d %%D in ("%USERPROFILE%\.jdks\*") do call :try_java "%%D\bin\java.exe"
if defined JAVA goto :run

echo ERROR: JDK 21 or newer not found. Install JDK 21+ (Temurin or Corretto)
echo   into C:\Program Files\Java or set JAVA_HOME.
pause
exit /b 1

:run
"%JAVA%" -Dmaven.multiModuleProjectDirectory="%BASE%." -classpath "%JAR%" org.apache.maven.wrapper.MavenWrapperMain %*
set "RC=%ERRORLEVEL%"
endlocal & exit /b %RC%

:noprobs
echo ERROR: %PROPS% not found. Run this script from the project root.
pause
exit /b 1

rem --- годится ли java.exe: существует и версия не ниже 21 ---
:try_java
if defined JAVA exit /b 0
if not exist "%~1" exit /b 0
"%~1" -version > "%VERFILE%" 2>&1
set "VER="
set "MAJ="
for /f "tokens=3" %%V in ('findstr /i /c:"version" "%VERFILE%"') do if not defined VER set "VER=%%~V"
for /f "delims=." %%M in ("!VER!") do set "MAJ=%%M"
echo !MAJ!| findstr /r "^[1-9][0-9]*$" > nul
if errorlevel 1 exit /b 0
if !MAJ! LSS 21 exit /b 0
set "JAVA=%~1"
exit /b 0