@echo off
chcp 65001 >nul
title Respira Belleza - Compilar
cd /d "%~dp0"
REM Configuracion del Maven Wrapper (descarga Maven automaticamente)
if not exist ".mvn\wrapper\maven-wrapper.properties" (
  mkdir ".mvn\wrapper" 2>nul
  > ".mvn\wrapper\maven-wrapper.properties" (
    echo wrapperVersion=3.3.4
    echo distributionType=only-script
    echo distributionUrl=https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven/3.9.11/apache-maven-3.9.11-bin.zip
  )
)
if not exist logs mkdir logs
if exist "config\java.txt" (
  set /p JAVA_EXE=<"config\java.txt"
)
if defined JAVA_EXE for %%I in ("%JAVA_EXE%") do for %%J in ("%%~dpI..") do set "JAVA_HOME=%%~fJ"
REM Si no hay config\java.txt, se busca un JDK instalado (Program Files\Java, .jdks de IntelliJ, Temurin)
if not defined JAVA_EXE for /d %%D in ("%ProgramFiles%\Java\jdk-2*" "%ProgramFiles%\Eclipse Adoptium\jdk-2*" "%USERPROFILE%\.jdks\*") do if exist "%%~D\bin\javac.exe" set "JAVA_HOME=%%~D"
echo Usando JAVA_HOME=%JAVA_HOME%
echo Compilando... (detalle en logs\build.log)
call mvnw.cmd -B -DskipTests clean package > logs\build.log 2>&1
if errorlevel 1 (
  echo FALLO la compilacion. Ultimas lineas:
  powershell -NoProfile -Command "Get-Content logs\build.log -Tail 40"
) else (
  echo OK: target\respira-belleza.jar
)
echo FIN > logs\build.done
