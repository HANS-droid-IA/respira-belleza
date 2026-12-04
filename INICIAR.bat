@echo off
chcp 65001 >nul
title Respira Belleza COMPLETO - Servidor (no cierres esta ventana)
cd /d "%~dp0"
if not exist "target\respira-belleza.jar" (
  echo  No se encontro target\respira-belleza.jar
  pause
  exit /b 1
)
set "JAVA_EXE=java"
if exist "config\java.txt" set /p JAVA_EXE=<"config\java.txt"
echo.
echo  Respira Belleza (version completa) se esta iniciando en http://localhost:8082
echo  Pagina web: http://localhost:8082   ·   Intranet: http://localhost:8082/intranet/
echo  Deja esta ventana abierta mientras usas el sistema. Para apagarlo, cierrala.
echo.
start "" /min powershell -NoProfile -WindowStyle Hidden -Command "for($i=0;$i -lt 120;$i++){try{Invoke-WebRequest 'http://localhost:8082/' -UseBasicParsing -TimeoutSec 2 | Out-Null; Start-Process 'http://localhost:8082'; break}catch{Start-Sleep 1}}"
"%JAVA_EXE%" -jar "target\respira-belleza.jar"
echo.
echo  El servidor se detuvo. Si fue un error, revisa el mensaje de arriba.
pause
