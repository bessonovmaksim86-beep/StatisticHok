@echo off
REM ============================================================
REM  Zapusk prilozheniya "Statistika / Stratejii" (JavaFX)
REM  Dvojnoj klik po etomu fajlu = otkryvaetsya okno-programma
REM
REM  VAZHNO: vse proverki sdelany cherez GOTO, a ne cherez bloki
REM  "if ( ... )". PUT' PROEKTA SODERZHIT SKOBI
REM  (napimer: demo1(15.01.2026)) - cmd zakryvaet im blok ranshe
REM  vremeni i poluchaetsya "Nepredvidennoe: ...\target\classes".
REM  Soobscheniya - latinicej, chtoby ne zaviset' ot koda konsoli.
REM ============================================================
setlocal EnableDelayedExpansion

REM --- System32 vsegda v PATH (net, find, copy i prochie) ---
set "PATH=%SystemRoot%\system32;%SystemRoot%;%SystemRoot%\System32\Wbem;%PATH%"

cd /d "%~dp0"

REM --- JDK: snachala Total'skij, potom lyuboj v .jdks, potom Program Files ---
set "JAVA=C:\Users\User\.jdks\corretto-20.0.2.1\bin\java.exe"
if exist "%JAVA%" goto :java_ok
for /d %%D in ("C:\Users\User\.jdks\*") do if exist "%%D\bin\java.exe" set "JAVA=%%D\bin\java.exe"
if exist "%JAVA%" goto :java_ok
for /d %%D in ("%ProgramFiles%\Java\*") do if exist "%%D\bin\java.exe" set "JAVA=%%D\bin\java.exe"
if exist "%JAVA%" goto :java_ok

echo.
echo OSHIBKA: ne naiden Java (nujen JDK 17 ili 21).
echo Proverye papki: C:\Users\User\.jdks  i  C:\Program Files\Java
echo.
pause
exit /b 1

:java_ok
echo Ispol'zuyus Java: %JAVA%

REM --- papka s Maven-bibliotekami ---
set "M2=C:\Users\User\.m2\repository"

REM --- JavaFX: nuzhny IMENNO -win.jar, imenno v nih k lassy ---
set "FX=%M2%\org\openjfx\javafx-base\20-ea+4\javafx-base-20-ea+4-win.jar"
set "FX=%FX%;%M2%\org\openjfx\javafx-graphics\20-ea+4\javafx-graphics-20-ea+4-win.jar"
set "FX=%FX%;%M2%\org\openjfx\javafx-controls\20-ea+4\javafx-controls-20-ea+4-win.jar"
set "FX=%FX%;%M2%\org\openjfx\javafx-fxml\20-ea+4\javafx-fxml-20-ea+4-win.jar"
set "FX=%FX%;%M2%\org\openjfx\javafx-media\20-ea+4\javafx-media-20-ea+4-win.jar"
set "FX=%FX%;%M2%\org\openjfx\javafx-web\20-ea+4\javafx-web-20-ea+4-win.jar"
set "FXTEST=%M2%\org\openjfx\javafx-controls\20-ea+4\javafx-controls-20-ea+4-win.jar"
if exist "%FXTEST%" goto :fx_ok

echo.
echo OSHIBKA: ne najdeny biblioteki JavaFX v %M2%
echo Sborte proekt cherez IDE (Maven ^> Generate ^> Reload) ili
echo vypolnite: mvnw.cmd dependency:resolve
echo.
pause
exit /b 1

:fx_ok

REM --- ostal'nye biblioteki ---
set "LIB=%M2%\org\controlsfx\controlsfx\11.1.2\controlsfx-11.1.2.jar"
set "LIB=%LIB%;%M2%\org\jsoup\jsoup\1.10.2\jsoup-1.10.2.jar"
set "LIB=%LIB%;%M2%\e-iceblue\spire.doc.free\5.3.2\spire.doc.free-5.3.2.jar"
set "LIB=%LIB%;%M2%\com\mysql\mysql-connector-j\9.1.0\mysql-connector-j-9.1.0.jar"
set "LIB=%LIB%;%M2%\org\jfree\jfreechart\1.5.3\jfreechart-1.5.3.jar"

set "SRC=%~dp0src\main\resources"
set "DST=%~dp0target\classes"

REM --- klassy proekta ---
set "MAIN=%DST%\com\example\demo1\Launcher.class"
if exist "%MAIN%" goto :res_ok

echo.
echo OSHIBKA: net skompilirovannykh klassov v %DST%
echo Snachala sborte proekt: v IDE ^> Build ^> Build Project,
echo ili poprosite AI-ponomoshnika sobrat' proekt.
echo.
pause
exit /b 1

:res_ok

REM --- resursy (FXML) obyazatel'ny: bez nih "Location is not set" ---
if not exist "%DST%\com\example\demo1" mkdir "%DST%\com\example\demo1"
copy /y "%SRC%\com\example\demo1\*.fxml" "%DST%\com\example\demo1\" > nul
if not exist "%DST%\META-INF" mkdir "%DST%\META-INF"
copy /y "%SRC%\META-INF\*.*" "%DST%\META-INF\" > nul

set "FXML=%DST%\com\example\demo1\hello-view.fxml"
if exist "%FXML%" goto :mysql_check

echo.
echo OSHIBKA: ne naiden fail interfejsa hello-view.fxml
echo Ozhidaelsya v: %FXML%
echo.
pause
exit /b 1

:mysql_check

REM --- MySQL dolzhen byt' zapushchen (sluzhba MySQL80) ---
net start | find /i "MySQL" > nul
if errorlevel 1 goto :no_mysql
goto :launch

:no_mysql
echo.
echo VNIMANIE: sluzhba MySQL ne zapushchena.
echo Bez nee prilozhenie ne uvidit dannye iz bazy.
echo Zapustite: Windows Services ^> MySQL80 ^> Zapustit'
echo.

:launch
echo Zapuskayu prilozhenie...
"%JAVA%" ^
    -Dfile.encoding=UTF-8 ^
    --module-path "%FX%" ^
    --add-modules javafx.controls,javafx.fxml ^
    -cp "%DST%;%LIB%" ^
    com.example.demo1.Launcher

if errorlevel 1 goto :failed
endlocal
exit /b 0

:failed
echo.
echo Prilozhenie zapatilos' s oshibkoj (kod %errorlevel%).
echo Skopirujte tekst vyshe i prishlite ego AI-ponomoshniku.
echo.
pause
endlocal
exit /b 1
