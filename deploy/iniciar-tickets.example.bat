@echo off
setlocal
REM ==== Plantilla de arranque en produccion ====
REM Copia este archivo como iniciar-tickets.bat junto al JAR y completa los valores reales.
REM La copia con credenciales NO se sube a Git (esta excluida en .gitignore).
REM Si una clave contiene el signo de porcentaje, escribelo dos veces.

set "SPRING_PROFILES_ACTIVE=prod"
set "DB_URL=jdbc:postgresql://localhost:55432/tickets"
set "DB_USER=tickets"
set "DB_PASSWORD=CAMBIAR"
REM Minimo 32 caracteres aleatorios. scripts\Initialize-Local.ps1 genera uno valido en .env.
set "JWT_SECRET=CAMBIAR"
REM Clave del usuario "prometheus" para /actuator/prometheus. Vacia = metricas cerradas.
REM Debe coincidir con monitoring\prometheus\metrics-password.txt.
set "METRICS_PASSWORD="
set "SERVER_PORT=8080"
REM 127.0.0.1 solo atiende en esta maquina; usa 0.0.0.0 detras de un proxy HTTPS.
set "SERVER_ADDRESS=127.0.0.1"

REM La app requiere Java 21: se usa JAVA_HOME si esta definido.
set "JAVA_CMD=java"
if defined JAVA_HOME set "JAVA_CMD=%JAVA_HOME%\bin\java.exe"

REM Ejecuta desde la carpeta del script para que logs\ se cree junto al JAR.
cd /d "%~dp0"
set "JAR="
for %%F in (tickets-*.jar) do set "JAR=%%F"
if not defined JAR (
  echo No se encontro tickets-*.jar en %~dp0
  exit /b 1
)

"%JAVA_CMD%" -jar "%JAR%"
