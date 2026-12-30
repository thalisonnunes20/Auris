@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion
title Auris Server

set "ROOT_DIR=%~dp0"
set "SERVER_DIR=%ROOT_DIR%server"
set "SERVER_EXE=%SERVER_DIR%\auris-server.exe"

rem Carrega variaveis do arquivo .env na raiz, se existir
if exist "%ROOT_DIR%.env" (
    for /f "usebackq tokens=1,* delims==" %%A in ("%ROOT_DIR%.env") do (
        set "LINE_KEY=%%A"
        if not "!LINE_KEY!"=="" if not "!LINE_KEY:~0,1!"=="#" (
            set "LINE_VAL=%%~B"
            set "!LINE_KEY!=!LINE_VAL!"
        )
    )
)

if not defined AURIS_PORT set "AURIS_PORT=8787"
if not defined AURIS_WEB_PORT set "AURIS_WEB_PORT=8788"
if not defined AURIS_DATA_DIR set "AURIS_DATA_DIR=%ROOT_DIR%data"
if not defined AURIS_LIBRARY_DIR set "AURIS_LIBRARY_DIR=!AURIS_DATA_DIR!\library"
if not defined AURIS_SERVER_NAME set "AURIS_SERVER_NAME=Auris Server"

where go >nul 2>nul
if errorlevel 1 (
    echo [ERRO] Go nao encontrado no PATH.
    echo Instale o Go em https://go.dev/dl/ e tente novamente.
    pause
    exit /b 1
)

echo ========================================================
echo   Auris Server - Compilando binario...
echo ========================================================
pushd "%SERVER_DIR%" >nul
go build -o "%SERVER_EXE%" ./cmd/auris-server
if errorlevel 1 (
    popd >nul
    echo.
    echo [ERRO] Falha ao compilar o servidor Go.
    pause
    exit /b 1
)
popd >nul

echo.
echo ========================================================
echo   !AURIS_SERVER_NAME! pronto na rede (0.0.0.0)
echo ========================================================
echo.
echo   Local:
echo     API (app Android): http://localhost:!AURIS_PORT!
echo     Web (navegador):   http://localhost:!AURIS_WEB_PORT!
echo.
echo   Na rede:
for /f "usebackq delims=" %%I in (`powershell -NoProfile -Command "Get-NetIPAddress -AddressFamily IPv4 | Where-Object { $_.IPAddress -notlike '127.*' -and $_.IPAddress -notlike '169.254.*' } | Select-Object -ExpandProperty IPAddress -Unique"`) do (
    echo     API: http://%%I:!AURIS_PORT!   ^|   Web: http://%%I:!AURIS_WEB_PORT!
)
echo.
echo   Pastas do servidor:
echo     Musicas manuais (drop-in): !AURIS_LIBRARY_DIR!
echo     Spotify / YouTube / Uploads: !AURIS_DATA_DIR!\media\
echo.
if defined AURIS_API_TOKEN (
    if not "!AURIS_API_TOKEN!"=="" (
        echo   Autenticacao: ATIVADA (token configurado no .env)
    ) else (
        echo   Autenticacao: ABERTA (sem token)
    )
) else (
    echo   Autenticacao: ABERTA (sem token)
)
echo.
echo   Dica: se o Firewall do Windows perguntar, clique em
echo         "Permitir acesso" (Redes privadas/publicas).
echo   Pressione Ctrl+C para encerrar.
echo ========================================================
echo.

"%SERVER_EXE%"
set "EXIT_CODE=%ERRORLEVEL%"
echo.
echo Servidor encerrado (codigo %EXIT_CODE%).
pause
exit /b %EXIT_CODE%
