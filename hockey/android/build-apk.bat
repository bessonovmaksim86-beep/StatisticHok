@echo off
rem ---------------------------------------------------------------------------
rem Сборка APK в обход gradlew.bat.
rem
rem Путь к проекту содержит скобки (demo1(15.01.2026)), а cmd.exe разбор
rem gradlew.bat на них роняет. Поэтому wrapper-jar запускается напрямую через
rem java — так Gradle стартует из любого пути.
rem
rem Использование:  build-apk.bat assembleDebug
rem                 build-apk.bat assembleRelease
rem ---------------------------------------------------------------------------
setlocal
cd /d "%~dp0"

if not defined JAVA_HOME set "JAVA_HOME=C:\Program Files\Java\jdk-17"
if not exist "%JAVA_HOME%\bin\java.exe" (
    echo JAVA_HOME не задан и java не найдена по умолчанию: "%JAVA_HOME%"
    exit /b 1
)

"%JAVA_HOME%\bin\java" -Xmx64m -Xms64m -classpath "gradle\wrapper\gradle-wrapper.jar" org.gradle.wrapper.GradleWrapperMain %*
endlocal