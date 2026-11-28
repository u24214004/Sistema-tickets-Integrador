# TechConsulting Perú · Sistema de tickets

Primer incremento del APF3 del curso Integrador I, UTP. Implementa acceso y gestión inicial de tickets del alcance recortado. Las funciones de horas, bolsas, SLA y liquidación se desarrollarán en la siguiente etapa.

## Funciones disponibles

- Login real con BCrypt y JWT de una hora.
- Dos roles: INTERNO (administrador/consultor) y CLIENTE.
- Creación, listado paginado, filtros, detalle y edición de tickets.
- Cambio de estado reservado al equipo INTERNO; el cliente puede corregir asunto, descripción y severidad de sus tickets.
- Asignación de un responsable del equipo INTERNO desde el detalle del ticket (o "Asignarme"), columna Responsable en la bandeja y filtro "Asignados a mí" / "Sin asignar". El cliente ve quién atiende su ticket, pero no puede asignar.
- Correlativo estable TC-AÑO-ID, calculado a partir del identificador y la fecha de creación.
- Indicadores consultados en la API: total, abiertos, en proceso y resueltos.
- Aislamiento de empresas en el backend; el cliente no elige otra empresa.
- Historial en `ticket_events` dentro de la misma transacción: creación (`CREACION`), cambio de estado (`CAMBIO_ESTADO`, con estado anterior y nuevo) y edición (`EDICION`, con los campos modificados) y asignación (`ASIGNACION`, con el nombre del responsable). El detalle del ticket muestra este historial como línea de tiempo, con autor y fecha de cada movimiento.
- Migraciones Flyway, Logback con rotación y Commons Lang para normalización.
- Exportación Excel de tickets con Apache POI y resúmenes preparados con Guava.

## Tecnologías

Java 21, Spring Boot 3.5.16, Spring Security, Spring Data JPA, PostgreSQL, Maven Wrapper; React 19, TypeScript, Vite y CSS adaptable. H2 se utiliza exclusivamente en el perfil de demostración y las pruebas rápidas. El frontend usa componentes pequeños sin una dependencia adicional de UI.

## Arranque rápido sin configurar PostgreSQL

Requiere JDK 21 y Node compatible con Vite (el desarrollo fue verificado con Node 24.11.1). Ejecuta desde la raíz en dos terminales PowerShell:

```powershell
# Terminal 1
.\scripts\Start-Backend.ps1 -Demo

# Terminal 2
.\scripts\Start-Frontend.ps1
```

Abre http://localhost:5173. El perfil demo usa una base de datos en memoria: los registros se pierden al reiniciar el backend. No modifica el PostgreSQL instalado.

## Ejecución con PostgreSQL persistente

Con Docker Desktop en ejecución:

```powershell
.\scripts\Initialize-Local.ps1
docker compose -p tickets-apf3 up -d --wait
.\scripts\Start-Backend.ps1 -SeedDemo
```

Ejecuta el frontend en otra terminal. Docker publica PostgreSQL en 55432, sin interferir con un servidor instalado en 5432. Los datos se conservan en el volumen tickets-apf3_tickets_data. `-SeedDemo` crea cuentas ficticias solo si no hay usuarios; no usarlo para datos reales. Para posteriores arranques puedes omitirlo.

Para usar tu propio PostgreSQL, configura DB_URL, DB_USER y DB_PASSWORD en .env. El usuario necesita permisos de creación de tablas en una base dedicada. Configura también JWT_SECRET con al menos 32 bytes. El arranque normal requiere este secreto y no crea cuentas de prueba automáticamente.

## Arranque directo desde terminal (sin scripts)

Spring Boot carga automáticamente el archivo `.env` de la raíz al ejecutar desde `backend` o desde la raíz del proyecto. El archivo utiliza líneas `CLAVE=valor` sin comillas ni instrucciones `export`. Las variables del entorno conservan prioridad; si quedaron valores antiguos en la terminal, abre una terminal nueva.

Con JDK 21 activo y PostgreSQL iniciado:

```powershell
cd backend
.\mvnw.cmd spring-boot:run
```

Si el contenedor está detenido, desde la raíz ejecuta antes `docker compose -p tickets-apf3 up -d --wait`. En otra terminal, entra a `frontend` y ejecuta `npm.cmd run dev`.

Si Maven utiliza otro JDK, configura Java 21 en esa terminal:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21.0.10'  # ajusta a tu instalación de JDK 21
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

## Perfiles de configuración

| Perfil | Uso | Base de datos | Configuración |
| --- | --- | --- | --- |
| `dev` (por defecto) | Programar en local | PostgreSQL de `compose.yml` | `application-dev.yml`; lee `.env`, muestra el SQL y usa logs DEBUG |
| `prod` | Despliegue | PostgreSQL indicado por variables | `application-prod.yml`; sin valores por defecto, sin SQL en consola, logs INFO |
| `demo` | Probar sin instalar nada | H2 en memoria con datos ficticios | `application-demo.yml` |
| `test` | Pruebas automáticas | H2 en memoria | `src/test/resources/application-test.yml` |

`application.yml` tiene lo común a todos: Flyway controla el esquema (`ddl-auto: validate`), los errores no muestran detalles internos y Actuator publica solo `/actuator/health`, sin detalles y sin pedir inicio de sesión.

## Cómo desplegar (un solo JAR en perfil prod)

En producción el frontend compilado viaja dentro del JAR: un solo archivo, un solo puerto y sin CORS. `scripts/Build-Release.ps1` hace los tres pasos y no omite las pruebas; si alguna falla, no se genera el JAR.

1. **Compilar e integrar** (frontend → `backend/src/main/resources/static` → `mvn clean package`) y copiar el resultado a la carpeta que hace de servidor:

   ```powershell
   .\scripts\Build-Release.ps1 -DeployDir C:\despliegue\tickets
   ```

   Se generan `backend\target\tickets-0.8.0.jar` y, en la carpeta de despliegue, el JAR más `iniciar-tickets.bat`, copiado desde la plantilla `deploy\iniciar-tickets.example.bat`.

2. **Configurar el servidor**: en `C:\despliegue\tickets\iniciar-tickets.bat`, completa `DB_URL`, `DB_USER`, `DB_PASSWORD` y `JWT_SECRET` (32 caracteres o más). Ese archivo queda fuera de Git. Para PostgreSQL local, inicia antes `docker compose -p tickets-apf3 up -d --wait`.

3. **Ejecutar**: doble clic en `iniciar-tickets.bat`. La consola debe mostrar `The following 1 profile is active: "prod"`, y los logs se escriben en `C:\despliegue\tickets\logs\tickets.log`.

4. **Verificar**:

   | Nº | Verificación | Resultado esperado |
   | --- | --- | --- |
   | 1 | `http://localhost:8080/actuator/health` | `{"status":"UP"}` sin iniciar sesión |
   | 2 | `http://localhost:8080` | Pantalla de inicio de sesión; luego, la bandeja de tickets |
   | 3 | `http://localhost:8080/api/tickets` | `401` sin token; la app muestra los datos tras iniciar sesión |
   | 4 | Exportar Excel desde la bandeja | Descarga `tickets.xlsx` |
   | 5 | `C:\despliegue\tickets\logs` | Existe `tickets.log` con el arranque |
   | 6 | Consola del servidor | Perfil `prod` activo y sin líneas de SQL |

Problemas frecuentes:

| Síntoma | Causa | Solución |
| --- | --- | --- |
| `'url' must start with "jdbc"` | `DB_URL` no está definida | Revisa `iniciar-tickets.bat` |
| `JWT_SECRET debe contener al menos 32 bytes` | Falta `JWT_SECRET` o es corto | Usa un valor aleatorio de 32 caracteres o más |
| `Connection to localhost:55432 refused` | PostgreSQL no está iniciado | `docker compose -p tickets-apf3 up -d --wait` |
| `UnsupportedClassVersionError` | Se ejecutó con un Java anterior a 21 | Define `JAVA_HOME` con un JDK 21; el `.bat` lo usa automáticamente |
| `/` responde `404` "Recurso no encontrado" | El JAR se generó sin el frontend | Genera el JAR con `Build-Release.ps1`, no con `mvnw package` solo |

## Asignación e historial de tickets

| Endpoint | Quién | Descripción |
| --- | --- | --- |
| `GET /api/users/agents` | INTERNO | Usuarios internos que pueden ser responsables |
| `PUT /api/tickets/{id}/assignee` | INTERNO | Cuerpo `{"assigneeId": 2}`; `null` deja el ticket sin responsable |
| `GET /api/tickets/{id}/events` | Todos (cliente: solo su empresa) | Historial cronológico: acción, detalle, autor y fecha |
| `GET /api/tickets?assignee=me` | Todos | Tickets asignados al usuario actual; `assignee=none` lista los que no tienen responsable |

Un CLIENTE que intenta asignar recibe `403`, y asignar a un usuario CLIENTE responde `400`. Asignar al mismo responsable no genera un nuevo evento. La columna `tickets.assignee_id` se crea con la migración `V3__ticket_assignee.sql`.

## Exportar tickets a Excel (POI + Guava)

En la bandeja pulsa **Exportar Excel**. El archivo `tickets.xlsx` contiene detalle de tickets y una hoja de resumen por estado y severidad. Respeta los filtros activos, incluye todas las páginas y mantiene los permisos de cada empresa. El máximo predeterminado es 5000 tickets: si se excede, se pide filtrar, sin truncar el archivo.

- Apache POI 5.5.1 crea y permite verificar el `.xlsx`, con cabeceras, filtros, fechas y fórmulas evaluadas.
- Guava 33.7.2-jre agrupa los tickets mediante `Multimaps.index` / `ImmutableListMultimap`, crea una colección inmutable y mide duración con `Stopwatch`.
- Logback registra identificador del actor, número de registros y tiempo de generación en `backend/logs/tickets.log`.

El endpoint autenticado es `GET /api/reports/tickets.xlsx`, con parámetros opcionales `status` y `severity`. Es un reporte operativo; la liquidación de horas sigue pendiente. No se necesitan cambios en las tablas.

Reinicia el backend después de actualizar las dependencias.

## Monitoreo (Actuator, Prometheus y Grafana)

La app publica métricas con Micrometer en `/actuator/prometheus`: tráfico, latencia con histograma para el p95, errores, JVM, CPU, pool de conexiones HikariCP y la métrica propia `tickets_login_attempts_total`. El endpoint exige el usuario `prometheus` con la contraseña de `METRICS_PASSWORD`; si la variable está vacía, las métricas quedan cerradas. `/actuator/health` sigue siendo público.

| Archivo | Contenido |
| --- | --- |
| `monitoring/prometheus/prometheus.yml` | Job `tickets` cada 5 s con autenticación Basic |
| `monitoring/prometheus/alertas.yml` | 7 alertas: caída, errores 5xx, latencia, Excel lento, pool saturado, heap alto y fuerza bruta |
| `monitoring/grafana/dashboard-tickets.json` | Dashboard importable con las 4 señales doradas, CPU, login y pool |
| `scripts/Invoke-Load.ps1` | Genera tráfico autenticado contra la API |
| `scripts/Get-SystemHealth.ps1` | Semáforo de CPU, RAM, disco, logs y puertos |

Los pasos completos, las consultas PromQL y la matriz del plan están en [el plan de monitoreo](docs/monitoreo/PLAN_MONITOREO.md).

## Cuentas ficticias de demostración

Todas utilizan la contraseña **Demo2026!**, únicamente en demo o con SeedDemo:

| Cuenta | Perfil | Empresa |
| --- | --- | --- |
| equipo@demo.local | Interno | Todas |
| consultor@demo.local | Interno (Lucía Ramos, responsable del primer ticket) | Todas |
| cliente@demo.local | Cliente | Andina Industrial |
| otrocliente@demo.local | Cliente | Comercial del Pacífico |

## Comprobaciones

```powershell
# En backend, con JAVA_HOME apuntando al JDK 21
.\mvnw.cmd test
.\mvnw.cmd package
.\mvnw.cmd dependency:tree

# En frontend
npm.cmd ci
npm.cmd test
npm.cmd run build
npm.cmd run format:check
```

Para repetir la suite con PostgreSQL real, ejecuta `scripts/Test-Postgres.ps1` desde la raíz con el contenedor iniciado.

La suite de API verifica autenticación, manipulación de JWT, separación de clientes, creación, edición, permisos de cambio de estado, historial y validación. Las pruebas React verifican acceso, rechazo de credenciales y envío del formulario.

## Seguridad y límites de este incremento

El token se conserva solo en memoria del navegador; recargar exige iniciar sesión. Salir descarta el token local, pero no revoca JWT ya emitidos (expiran a la hora). Se usa Authorization Bearer, sin cookies de autenticación, por lo que CSRF está deshabilitado en esta API stateless. Las contraseñas y los tokens no se registran en logs. .env está excluido de Git. Los servicios se enlazan a loopback para uso local.

Los tickets se crean abiertos. Solo un usuario INTERNO puede cambiar el estado; si un CLIENTE lo intenta, la API responde `403`. Los indicadores no simulan actividad. El historial se muestra en el detalle del ticket con las mismas reglas de visibilidad que el ticket; no se garantiza inmutabilidad frente a administradores de la base de datos.

El login limita los intentos fallidos: tras 5 fallos seguidos de una misma cuenta, o 20 desde una misma dirección IP, responde `429` con la cabecera `Retry-After` durante 15 minutos. Los límites se ajustan con `LOGIN_MAX_FAILURES_PER_ACCOUNT`, `LOGIN_MAX_FAILURES_PER_ADDRESS` y `LOGIN_LOCK_DURATION` (por ejemplo `15m`). Todas las respuestas incluyen `Content-Security-Policy`, `X-Frame-Options`, `Referrer-Policy`, `Permissions-Policy` y `X-Content-Type-Options`; `Strict-Transport-Security` se envía solo sobre HTTPS. El detalle está en el [reporte de hallazgos de seguridad](docs/seguridad/REPORTE_HALLAZGOS.md).

Antes de una publicación real faltan HTTPS, gestión de cuentas y revisión de seguridad del despliegue. El código está en GitHub, pero la aplicación no se ha desplegado en la nube.

## Documentación

- [Plan de monitoreo](docs/monitoreo/PLAN_MONITOREO.md)
- [Reporte de hallazgos de seguridad](docs/seguridad/REPORTE_HALLAZGOS.md)
