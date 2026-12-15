@echo off
rem Vibe Manager build/test entry. Gradle unit tests break on the Korean path, so build from R: (subst).
setlocal
for %%I in ("%~dp0..") do set "ROOT=%%~fI"
if not exist R:\app\build.gradle.kts subst R: "%ROOT%"
if not exist R:\app\build.gradle.kts (echo R: drive is not this project & exit /b 1)
if not defined ATTENDROUTE_JDK set "ATTENDROUTE_JDK=C:\Program Files\Eclipse Adoptium\jdk-17.0.20.8-hotspot"
set "JAVA_HOME=%ATTENDROUTE_JDK%"
cd /d R:\ || exit /b 1
call R:\gradlew.bat %*
