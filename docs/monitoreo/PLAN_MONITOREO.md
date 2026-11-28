# Plan de monitoreo · Sistema de tickets

Aplicación del taller S31 (Monitoreo de aplicaciones con herramientas libres) al proyecto. Cubre los tres pilares, logs, rendimiento y salud del sistema operativo, más las alertas. Es la base del plan de monitoreo de la sesión 32.

## 1. Arquitectura

| Componente | Función | Dirección |
| --- | --- | --- |
| App de tickets (Spring Boot) | Escribe logs y publica métricas con Actuator y Micrometer | `http://localhost:8080` |
| `/actuator/health` | Estado de la app y de la base de datos; público y sin detalles | `http://localhost:8080/actuator/health` |
| `/actuator/prometheus` | Métricas en formato Prometheus; exige el usuario `prometheus` | `http://localhost:8080/actuator/prometheus` |
| Prometheus | Lee las métricas cada 5 s, guarda el historial y evalúa las alertas | `http://localhost:9090` |
| Grafana OSS | Dashboard con las señales doradas | `http://localhost:3000` |
| PostgreSQL | Base de datos; sus conexiones se miden con HikariCP | `localhost:55432` |

### Por qué las métricas tienen contraseña

En el taller, `/actuator/prometheus` queda abierto, pero el mismo taller advierte que en producción no se expongan endpoints sin seguridad. Prometheus no puede obtener el JWT de un usuario, así que se usa una cadena de seguridad separada (`MetricsSecurityConfig`) con HTTP Basic:

- usuario `prometheus` y contraseña tomada de la variable `METRICS_PASSWORD`;
- si `METRICS_PASSWORD` está vacía, `/actuator/prometheus` e `/actuator/info` responden `403`: el valor por defecto es cerrado;
- un usuario de la app, aunque sea `INTERNO`, tampoco puede leer las métricas.

## 2. Puesta en marcha (Windows)

1. **App con métricas**: define `METRICS_PASSWORD` con un valor aleatorio largo. `scripts\Initialize-Local.ps1` lo genera en `.env` para instalaciones nuevas; en el despliegue va en `iniciar-tickets.bat`. Luego inicia la app como siempre.
2. **Prometheus**: descarga `prometheus-3.x.x.windows-amd64.zip` desde https://prometheus.io/download, desbloquéalo y descomprímelo. Copia ahí `monitoring/prometheus/prometheus.yml` y `alertas.yml`, y crea junto a ellos `metrics-password.txt` con el mismo valor de `METRICS_PASSWORD` (una sola línea, sin espacios).

   ```powershell
   .\promtool.exe check config prometheus.yml
   .\prometheus.exe --config.file=prometheus.yml
   ```

   En `http://localhost:9090` → Status → Target health, el job `tickets` debe aparecer en **UP**.
3. **Grafana**: descomprime Grafana OSS, ejecuta `.\bin\grafana-server.exe` y entra a `http://localhost:3000` (admin/admin). Agrega el data source Prometheus con `http://localhost:9090`, luego ve a Dashboards → New → Import, sube `monitoring/grafana/dashboard-tickets.json` y elige ese data source.
4. **Carga**: `powershell -ExecutionPolicy Bypass -File scripts\Invoke-Load.ps1` (con el perfil `demo`; en otro entorno usa `-Email` y `-Password` de una cuenta de prueba).
5. **Salud del SO**: `powershell -ExecutionPolicy Bypass -File scripts\Get-SystemHealth.ps1` (opcional: `-LogDir C:\despliegue\tickets\logs`).

## 3. Logs (pilar 1)

| Aspecto | Configuración |
| --- | --- |
| Biblioteca | SLF4J + Logback (`backend/src/main/resources/logback-spring.xml`) |
| Niveles | `prod`: INFO. `dev`: DEBUG solo para `pe.edu.utp.tickets` y el SQL de Hibernate |
| Archivo | `logs/tickets.log` junto al JAR (o `backend/logs` en desarrollo) |
| Rotación | Por día y cada 5 MB; 7 días de historia; tope total de 50 MB |
| Datos sensibles | No se registran contraseñas, tokens, emails ni contenido de tickets; solo ids, cantidades y la IP en los bloqueos de login |

Filtrar advertencias y errores, y contar errores:

```powershell
Select-String -Path .\logs\tickets.log -Pattern " WARN ", " ERROR "
(Select-String -Path .\logs\tickets.log -Pattern " ERROR ").Count
Get-Content .\logs\tickets.log -Wait -Tail 10
```

Mensajes clave para buscar:

| Mensaje | Nivel | Significado |
| --- | --- | --- |
| `Ticket creado id=...` | INFO | Operación normal |
| `Reporte Excel generado ... duracion_ms=...` | INFO | Duración de cada exportación |
| `Exportación rechazada ... estado_http=413` | WARN | Alguien pidió un reporte por encima del límite |
| `Inicio de sesión bloqueado temporalmente origen=...` | WARN | Se activó el límite de intentos (A07) |
| `Error inesperado de tipo ...` | ERROR | Falla real del servidor; siempre se investiga |

## 4. Métricas y las 4 señales doradas (pilar 2)

| Señal | Consulta PromQL | Panel del dashboard |
| --- | --- | --- |
| Disponibilidad | `up{job="tickets"}` | Disponibilidad |
| Tráfico | `sum by (status) (rate(http_server_requests_seconds_count{job="tickets", uri!~"/actuator.*"}[1m]))` | Tráfico (req/s) |
| Errores | `100 * sum(rate(http_server_requests_seconds_count{job="tickets", status=~"5.."}[1m])) / sum(rate(http_server_requests_seconds_count{job="tickets", uri!~"/actuator.*"}[1m]))` | Errores 5xx (%) |
| Latencia | `histogram_quantile(0.95, sum by (le, uri) (rate(http_server_requests_seconds_bucket{job="tickets", uri=~"/api/.*"}[1m])))` | Latencia p95 por endpoint |
| Saturación (JVM) | `100 * sum(jvm_memory_used_bytes{job="tickets", area="heap"}) / sum(jvm_memory_max_bytes{job="tickets", area="heap"} > 0)` | Memoria heap (%) |
| Saturación (CPU) | `100 * process_cpu_usage{job="tickets"}` | CPU del proceso (%) |
| Saturación (BD) | `sum(hikaricp_connections_pending{job="tickets"})` | Pool de conexiones |
| Seguridad | `60 * sum by (outcome) (rate(tickets_login_attempts_total{job="tickets"}[5m]))` | Inicios de sesión por resultado |

`tickets_login_attempts_total` es una métrica propia del proyecto, con la etiqueta `outcome` en `success`, `failure` o `blocked`. Nunca lleva emails ni IPs como etiqueta: eso expondría datos personales y multiplicaría las series.

## 5. Salud del sistema operativo y de la JVM (pilar 3)

| Recurso | Herramienta en Windows | Equivalente en Linux | Umbral |
| --- | --- | --- | --- |
| CPU | `Get-SystemHealth.ps1`, Administrador de tareas | `top`, `uptime` | Advertencia 70%, crítico 85% |
| RAM | `Get-SystemHealth.ps1`, Administrador de tareas | `free -h` | Advertencia 80%, crítico 90% |
| Disco | `Get-SystemHealth.ps1` | `df -h` | Advertencia 80%, crítico 90% |
| Tamaño de logs | `Get-SystemHealth.ps1` | `du -sh logs/` | Tope de rotación de 50 MB |
| Puertos 8080, 55432, 9090 y 3000 | `Get-SystemHealth.ps1`, `resmon` → Red | `ss -tulpn` | Cualquiera SIN RESPUESTA |
| Heap e hilos de la JVM | JConsole (`jconsole`, viene con el JDK) | `jcmd`, JConsole remoto | La memoria debe bajar tras un GC |

## 6. Alertas (`monitoring/prometheus/alertas.yml`)

| Alerta | Condición | `for` | Severidad | Acción |
| --- | --- | --- | --- | --- |
| AplicacionCaida | `up == 0` | 30 s | critical | Revisar la consola, `logs/tickets.log` y `/actuator/health`; reiniciar con `iniciar-tickets.bat` |
| TasaDeErroresAlta | 5xx > 5% | 1 min | warning | Buscar `Error inesperado` en los logs y revisar PostgreSQL |
| LatenciaApiAlta | p95 de `/api/**` (sin Excel) > 0.5 s | 2 min | warning | Ubicar el endpoint en el panel de latencia y revisar el pool |
| ExportacionExcelLenta | p95 del Excel > 2 s | 1 min | warning | Revisar las filas exportadas en los logs; bajar `app.reports.max-rows` si hace falta |
| PoolConexionesSaturado | conexiones pendientes > 0 | 1 min | warning | Revisar consultas lentas o subir `maximum-pool-size` |
| MemoriaHeapAlta | heap > 90% | 5 min | warning | Ver en JConsole si baja tras un GC; si no baja, analizar una fuga |
| PosibleFuerzaBruta | > 10 logins fallidos o bloqueados por minuto | 2 min | warning | Buscar `Inicio de sesión bloqueado` en los logs para identificar el origen |

El tiempo `for` evita falsas alarmas: un pico de un segundo no despierta a nadie, y una condición sostenida sí.

Cómo provocar cada alerta para la evidencia: **AplicacionCaida** se dispara deteniendo la app; **PosibleFuerzaBruta**, con varios logins fallidos desde distintas cuentas; las de latencia y errores aparecen solo si hay una falla real, porque la app no simula errores.

## 7. Matriz del mini plan de monitoreo

| Capa | Qué monitorear | Métrica o log | Herramienta | Umbral | Acción |
| --- | --- | --- | --- | --- | --- |
| Aplicación | Disponibilidad | `up`, `/actuator/health` | Prometheus | `0` durante 30 s | Reiniciar y revisar los logs del arranque |
| Aplicación | Errores del servidor | `http_server_requests_seconds_count{status=~"5.."}` | Prometheus + Grafana | > 5% durante 1 min | Buscar `Error inesperado` en `tickets.log` |
| Aplicación | Latencia de la API | p95 de `http_server_requests_seconds_bucket` | Prometheus + Grafana | > 0.5 s durante 2 min | Identificar el endpoint y la consulta lenta |
| Aplicación | Exportación a Excel | p95 de `/api/reports/tickets.xlsx` y log `duracion_ms` | Prometheus + Logback | > 2 s | Reducir filas o el límite del reporte |
| Seguridad | Fuerza bruta en el login | `tickets_login_attempts_total` y log `Inicio de sesión bloqueado` | Prometheus + Logback | > 10 por minuto durante 2 min | Identificar la IP de origen; bloquearla en el firewall si persiste |
| Base de datos | Pool de conexiones | `hikaricp_connections_pending` y `hikaricp_connections_active` | Prometheus + Grafana | Pendientes > 0 durante 1 min | Revisar consultas o el tamaño del pool |
| JVM | Memoria heap | `jvm_memory_used_bytes{area="heap"}` | Grafana + JConsole | > 90% durante 5 min | Analizar con JConsole; ajustar `-Xmx` |
| Sistema operativo | CPU, RAM y disco | `Get-SystemHealth.ps1` y `process_cpu_usage` | PowerShell + Grafana | CPU > 85%, RAM > 90%, disco > 90% | Liberar recursos o escalar el servidor |
| Sistema operativo | Espacio de logs | Tamaño de `logs/` | `Get-SystemHealth.ps1` | Más de 50 MB (indica que falla la rotación) | Revisar `logback-spring.xml` |

## 8. Evidencias del taller aplicadas al proyecto

| Nº | Evidencia | En este proyecto |
| --- | --- | --- |
| E1 | Respuesta JSON de la app | `http://localhost:8080/api/tickets` desde la app con sesión iniciada |
| E2 | Logs WARN/ERROR filtrados en PowerShell | `Select-String` de la sección 3 sobre `logs/tickets.log` |
| E3 | `/actuator/health` en UP | `http://localhost:8080/actuator/health` |
| E4 | Target UP y gráfico de p95 | Job `tickets` en Target health y la consulta de latencia |
| E5 | Dashboard con los 4 paneles | Dashboard importado "Tickets · Monitoreo" durante `Invoke-Load.ps1` |
| E6 | Salud del SO y JConsole | Salida de `Get-SystemHealth.ps1` y la pestaña Memoria de JConsole |
| E7 | Alerta en Firing | Detener la app y capturar `AplicacionCaida` en `http://localhost:9090/alerts` |
