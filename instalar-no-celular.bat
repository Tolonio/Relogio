@echo off
chcp 65001 >nul
title Instalar Questao pro Claude no celular
cd /d "%~dp0"
set "ADB="
where adb >nul 2>nul && set "ADB=adb"
if not defined ADB if exist "%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe" set "ADB=%LOCALAPPDATA%\Android\Sdk\platform-tools\adb.exe"
if not defined ADB if exist "%~dp0platform-tools\adb.exe" set "ADB=%~dp0platform-tools\adb.exe"
if defined ADB goto temadb
echo Baixando o adb (platform-tools do Google)...
curl -L -o platform-tools.zip https://dl.google.com/android/repository/platform-tools-latest-windows.zip
tar -xf platform-tools.zip
set "ADB=%~dp0platform-tools\adb.exe"
:temadb
"%ADB%" start-server
echo.
echo Conecte o celular no cabo USB. Se aparecer "Permitir depuracao USB?", toque em Permitir.
"%ADB%" wait-for-device
echo Instalando...
"%ADB%" install -r "%~dp0QuestaoProClaude.apk"
if errorlevel 1 goto falhou
echo Liberando acesso aos arquivos, notificacoes e bateria...
"%ADB%" shell appops set com.tolonio.questaoproclaude MANAGE_EXTERNAL_STORAGE allow
"%ADB%" shell pm grant com.tolonio.questaoproclaude android.permission.POST_NOTIFICATIONS
"%ADB%" shell appops set com.tolonio.questaoproclaude SYSTEM_ALERT_WINDOW allow
"%ADB%" shell settings put secure enabled_accessibility_services com.tolonio.questaoproclaude/com.tolonio.questaoproclaude.AutoSendService
"%ADB%" shell settings put secure accessibility_enabled 1
"%ADB%" shell dumpsys deviceidle whitelist +com.tolonio.questaoproclaude
"%ADB%" shell am start -n com.tolonio.questaoproclaude/.MainActivity
echo.
echo Pronto! O Questao pro Claude ja abriu no celular.
pause
exit /b 0
:falhou
echo.
echo A instalacao falhou. No Xiaomi: Configuracoes ^> Configuracoes adicionais ^> Opcoes do desenvolvedor,
echo ative "Depuracao USB" e "Instalar via USB" e rode este arquivo de novo.
pause
exit /b 1
