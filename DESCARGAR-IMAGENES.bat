@echo off
chcp 65001 >nul
title Respira Belleza - Descargar fotos de la web
cd /d "%~dp0"
echo.
echo  Descargando las fotos reales de la pagina web (Pixabay / Pexels)...
echo.
powershell -NoProfile -ExecutionPolicy Bypass -File "%~dp0scripts\descargar-imagenes.ps1"
echo.
echo  Recarga la pagina web (Ctrl + F5) para ver las fotos. No hace falta reiniciar el servidor.
pause
