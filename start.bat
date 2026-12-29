@echo off
REM ============================================================
REM  Zapusk "Hockey Statistics" - odna knopka
REM  Dvojnoj klik po etomu fajlu = server + avtomaticheski
REM  otkrytyj brauzer.
REM
REM  Dostup s drugikh mashin vseti:  http://<IP-etoj-mashiny>:8082
REM  (adres pechataetsya v okne pri zapuske)
REM
REM  VAZHNO: vse proverki sdelany cherez GOTO i CALL, a ne cherez
REM  bloki "if (...)". PUT' PROEKTA SODERZHIT SKOBI
REM  (napimer: demo1(15.01.2026)) - cmd zakryvaet im blok ranshe
REM  vremeni i poluchaetsya "Nepredvidennoe: ...".
REM  Soobscheniya - latinicej, chtoby ne zaviset' ot kodovoj
REM  stranicy konsoli.
REM ============================================================
setlocal EnableDelayedExpansion

REM --- system32 vsegda v PATH (netstat, taskkill, ipconfig, netsh) ---
set "PATH=%SystemRoot%\system32;%SystemRoot%;%SystemRoot%\System32\Wbem;%PATH%"
cd /d "%~dp0"

echo ============================================================
echo   HOCKEY STATISTICS - starting server...
echo ============================================================
echo.

REM ============================================================
REM  SHAZ 1. ishchem Java: snachala 21 (pod nej sborka), potom 21+
REM ============================================================
set "VERFILE=%TEMP%\hockey_java_ver.txt"
set "JAVA="

call :try_java "%ProgramFiles%\Java\jdk-21\bin\java.exe" 21
if defined JAVA goto :java_ok
for /d %%D in ("%ProgramFiles%\Java\jdk-21*") do call :try_java "%%D\bin\java.exe" 21
if defined JAVA goto :java_ok
for /d %%D in ("C:\Users\User\.jdks\*21*") do call :try_java "%%D\bin\java.exe" 21
if defined JAVA goto :java_ok
if defined JAVA_HOME call :try_java "%JAVA_HOME%\bin\java.exe" 21
if defined JAVA goto :java_ok

REM --- imenno 21 net, goditsya lyubaya versiya 21 i novshe ---
for /d %%D in ("C:\Users\User\.jdks\*") do call :try_java "%%D\bin\java.exe" 21
if defined JAVA goto :java_ok
for /d %%D in ("%ProgramFiles%\Java\*") do call :try_java "%%D\bin\java.exe" 21
if defined JAVA goto :java_ok

echo ERROR: Java 21 or newer not found.
echo Install JDK 21+ (for example Temurin or Corretto) and put it into
echo   C:\Users\^<you^>^.jdks   or   C:\Program Files\Java
echo.
pause
exit /b 1

:java_ok
echo Java:      %JAVA%

REM ============================================================
REM  SHAZ 2. proverka fajla jar
REM ============================================================
set "JAR=%~dp0hockey\backend\target\hockey-stats.jar"
if exist "%JAR%" goto :jar_ok

REM ============================================================
REM  SHAZ 2b. net jar - sobiraem sami (nuzhen JDK 21 i internet
REM  dlya pervogo spuska Maven; Node.js ne objazatelen)
REM ============================================================
echo.
echo Jar not found - building the project first, it takes a few minutes...
echo.
call "%~dp0hockey\build.bat" nopause
if not exist "%JAR%" goto :build_fail
echo.
echo Build finished.

:jar_ok
echo Jar:       %JAR%
goto :after_build

:build_fail
echo.
echo ERROR: build failed, %JAR% is still missing.
echo Read the messages above, or build by hand:
echo   cd hockey ^&^& build.bat
echo.
pause
exit /b 1

:after_build

REM ============================================================
REM  SHAZ 3. proverka sluzhby MySQL (tol'ko dlya obychnogo rezhima)
REM ============================================================
net start | find /i "MySQL" > nul
if errorlevel 1 goto :no_mysql
echo MySQL:     running
goto :fw_check

:no_mysql
echo.
echo WARNING: MySQL service is not running!
echo The server will start, but will not see data in the database.
echo Start it: Windows Services ^> MySQL80 ^> Start
echo Or use portable mode: --spring.profiles.active=portable
echo.
echo Continuing in 5 seconds... (Ctrl+C to abort)
call :pause_s 5

REM ============================================================
REM  SHAZ 4. branzmauer: otkryt li port 8082 dlya drugikh mashin
REM ============================================================
:fw_check
netsh advfirewall firewall show rule name="Hockey Stats 8082" > nul 2>&1
if errorlevel 1 goto :no_fw
echo Firewall:  port 8082 is open for the network
goto :free_port

:no_fw
echo.
echo NOTE: Windows firewall has no rule for port 8082.
echo The server will work on THIS computer, but other computers
echo on the network will NOT be able to connect.
echo Run this command ONCE in an ADMINISTRATOR command prompt:
echo   netsh advfirewall firewall add rule name="Hockey Stats 8082" dir=in action=allow protocol=TCP localport=8082
echo.

REM ============================================================
REM  SHAZ 5. esli port 8082 zanyat - snimayem starsyj process
REM ============================================================
:free_port
set "KILLED="
for /f "tokens=5" %%P in ('netstat -ano ^| findstr ":8082 " ^| findstr "LISTENING"') do call :kill_pid %%P

REM ============================================================
REM  SHAZ 6. uznaem vnutrenniy IP etoj mashiny
REM ============================================================
set "MYIP="
for /f "tokens=2 delims=:" %%A in ('ipconfig ^| findstr /c:"IPv4"') do call :try_ip "%%A"

echo.
echo ============================================================
echo   This computer:   http://localhost:8082
if defined MYIP echo   Other computers: http://!MYIP!:8082
echo   Stop server:     Ctrl+C in this window
echo ============================================================
echo.
echo Starting server, please wait 20-40 seconds...
echo.

REM --- otkryvaem brauzer, kogda server uspel podnyatsya ---
start "" cmd /c "ping -n 26 127.0.0.1 > nul & start http://localhost:8082"

REM --- server rabotaet v etom okne; Ctrl+C ego ostanavlivaet ---
REM Portable-rezhim (bez MySQL): data v .\data\hockey-stats.mv.db
if "%1"=="--portable" (
    "%JAVA%" --enable-native-access=ALL-UNNAMED -jar "%JAR%" --spring.profiles.active=portable
) else (
    "%JAVA%" --enable-native-access=ALL-UNNAMED -jar "%JAR%"
)

echo.
echo Server stopped.
pause
endlocal
exit /b 0

REM ============================================================
REM  PODPROGRAJJMY
REM ============================================================

REM --- podhodit li etot java.exe: versiya ne nizhe zadannoj (%2) ---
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
if !MAJ! LSS %2 exit /b 0
set "JAVA=%~1"
exit /b 0

REM --- ubiraem probedy, ishchem vnutrenniy adres 192.168/10/172 ---
:try_ip
if defined MYIP exit /b 0
set "T=%~1"
set "T=!T: =!"
echo !T!| findstr /r "^192\.168\. ^10\. ^172\." > nul
if errorlevel 1 exit /b 0
set "MYIP=!T!"
exit /b 0

REM --- snimayem starsyj server; kazhdyj PID tol'ko odin raz ---
:kill_pid
echo %KILLED%| find " %1 " > nul
if not errorlevel 1 exit /b 0
set "KILLED=%KILLED% %1 "
echo Stopping old server on port 8082 (PID %1)...
taskkill /PID %1 /F > nul 2>&1
call :pause_s 2
exit /b 0

REM --- zaderzhka na %1 sekund bez konsoli (timeout ejo trebuyet) ---
:pause_s
ping -n %1 127.0.0.1 > nul 2>&1
exit /b 0
