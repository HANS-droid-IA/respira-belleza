@echo off
REM Arranca la base de datos PostgreSQL del proyecto (puerto 5433).
REM Ejecutalo despues de reiniciar la PC y antes de pulsar Run en IntelliJ.
"C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "%LOCALAPPDATA%\RespiraBelleza\pgdata" -o "-p 5433" -l "%LOCALAPPDATA%\RespiraBelleza\pg.log" status >nul 2>&1
if %errorlevel%==0 (
  echo La base de datos ya esta encendida.
) else (
  start "" /b "C:\Program Files\PostgreSQL\18\bin\pg_ctl.exe" -D "%LOCALAPPDATA%\RespiraBelleza\pgdata" -o "-p 5433" -l "%LOCALAPPDATA%\RespiraBelleza\pg.log" start
  ping -n 5 127.0.0.1 >nul
  echo Base de datos encendida en el puerto 5433.
)
