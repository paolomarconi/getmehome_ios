@echo off
rem Opens the iPhone app's screens in a window on this PC, to try changes without a Mac.
rem Needs Java 17+ (Android Studio's copy is used if JAVA_HOME is not set).
cd /d "%~dp0.."
if not defined JAVA_HOME if exist "C:\Program Files\Android\Android Studio\jbr\bin\java.exe" set "JAVA_HOME=C:\Program Files\Android\Android Studio\jbr"
call gradlew.bat :composeApp:run
pause
