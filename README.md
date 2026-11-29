# TechConsulting Perú · Sistema de tickets

Proyecto del curso Integrador I, UTP. Mesa de servicio para TechConsulting Perú: tickets, conversación, asignación, historial, correos, registro de horas, bolsas de horas, liquidación mensual y administración. El SLA quedó fuera del alcance (trabajo futuro).

## Funciones disponibles

- Login real con BCrypt y JWT de una hora.
- Navegación con menú lateral (Inicio, Tickets, Mis horas, Bolsas de horas, Liquidación, Empresas, Usuarios y Mi perfil) y rutas en la URL: `#/inicio`, `#/tickets`, `#/tickets/12` y filtros como `#/tickets?status=ABIERTO`.
- Panel de inicio con indicadores, gráficos y actividad reciente, limitado a lo que cada rol puede ver.
- Conversación en cada ticket entre cliente y equipo, con notas internas que el cliente nunca ve.
- Administración de empresas y usuarios para el equipo interno, y página Mi perfil para cambiar la contraseña.
- Registro de horas por ticket (en tramos de 15 minutos), página **Mis horas** con la semana del consultor y horas del mes en el panel.
- Bolsas de horas por empresa con aviso por correo al 80 % y al 100 %, tarjeta **Mi bolsa** para el cliente y **liquidación mensual** con descarga en Excel.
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
- Notificaciones por correo al crear, asignar o cambiar el estado de un ticket, con plantilla HTML (Thymeleaf), envío asíncrono y reintentos.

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

Abre http://localhost:5173 (también funciona http://127.0.0.1:5173, la dirección que muestra Vite). El perfil demo usa una base de datos en memoria: los registros se pierden al reiniciar el backend. No modifica el PostgreSQL instalado.

## Ejecución con PostgreSQL persistente

Con Docker Desktop en ejecución:

```powershell
.\scripts\Initialize-Local.ps1
docker compose -p tickets-apf3 up -d --wait
.\scripts\Start-Backend.ps1 -SeedDemo
```

Ejecuta el frontend en otra terminal. Docker también levanta Mailpit, que recibe los correos en http://localhost:8025 sin enviarlos a nadie. Docker publica PostgreSQL en 55432, sin interferir con un servidor instalado en 5432. Los datos se conservan en el volumen tickets-apf3_tickets_data. `-SeedDemo` crea cuentas ficticias solo si no hay usuarios; no usarlo para datos reales. Para posteriores arranques puedes omitirlo.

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
| En desarrollo, el login dice "No pudimos conectar con el servidor" | El backend no está iniciado o aún arranca | Espera `Started TicketsApplication` en la consola del backend |

## Panel de inicio

Después de iniciar sesión se abre **Inicio** (`#/inicio`). Todo sale de `GET /api/dashboard`, que aplica el mismo alcance que la bandeja: un cliente solo ve los números de su empresa.

| Sección | Interno | Cliente |
| --- | --- | --- |
| Indicadores: tickets activos, resueltos y tiempo promedio de resolución | ✓ | ✓ |
| Indicadores: asignados a mí y sin asignar | ✓ | — |
| Indicador: en proceso | — | ✓ |
| Tickets registrados en los últimos 14 días (por día, hora de Lima) | ✓ | ✓ |
| Tickets por estado y por severidad | ✓ | ✓ |
| Carga por consultor y tickets activos por empresa | ✓ | — |
| Actividad reciente (últimos 8 movimientos) | ✓ | ✓ |

Los indicadores y las barras son enlaces: llevan a la bandeja ya filtrada (por ejemplo, "Sin asignar" abre `#/tickets?assignee=none`). Cada gráfico tiene **Ver tabla**, y sus valores también aparecen al pasar el mouse o con el teclado. El tiempo promedio de resolución mide, para los tickets resueltos, desde la creación hasta el último cambio a `RESUELTO` registrado en el historial.

Los gráficos no usan librerías: son componentes propios (`charts.tsx`) con un solo tono de verde, validado por contraste y saturación sobre fondo blanco. El enlace de los correos abre directamente el ticket (`APP_BASE_URL/#/tickets/{id}`).

## Registro de horas

El consultor registra el trabajo de cada ticket en la pestaña **Horas** del detalle: fecha, horas, descripción y si es facturable al cliente. La bandeja muestra el total de horas por ticket, el panel de inicio las horas del mes, y **Mis horas** (`#/horas`, solo equipo) la semana de trabajo de cada consultor, día por día y con enlace a cada ticket.

| Endpoint | Quién | Descripción |
| --- | --- | --- |
| `GET /api/tickets/{id}/time-entries` | Todos (cliente: solo su empresa) | Registros del ticket con total y horas facturables |
| `POST /api/tickets/{id}/time-entries` | INTERNO | `{"workDate":"2026-11-28","minutes":90,"description":"...","billable":true}`; `consultantId` opcional para registrar a nombre de otro consultor |
| `PUT /api/time-entries/{id}`, `DELETE /api/time-entries/{id}` | Autor del registro | Corregir o eliminar |
| `GET /api/time-entries/mine?from=&to=` | INTERNO | Registros propios en un rango de hasta 31 días |

Reglas (tabla `time_entries`, migración `V7__time_entries.sql`):

- Tramos de 15 minutos, como máximo 12 horas por consultor y día, y nunca en fechas futuras.
- **Solo el mes en curso está abierto** (hora de Lima). Los meses anteriores no aceptan registros ni cambios, para que la liquidación de un mes cerrado no cambie después.
- Cada consultor corrige o elimina solo los registros que hizo o que se registraron a su nombre. El cliente los ve, pero no puede modificarlos.
- Registrar, corregir o eliminar horas queda en el historial del ticket (`HORAS_REGISTRADAS`, `HORAS_CORREGIDAS`, `HORAS_ELIMINADAS`), con las horas y, si corresponde, el consultor.

## Bolsas de horas y liquidación

Una **bolsa** es el paquete de horas que una empresa compra para un periodo (por ejemplo, 40 h para noviembre). El equipo las administra en **Bolsas de horas** (`#/bolsas`). El cliente ve la suya en la tarjeta **Mi bolsa de horas** del inicio, y su detalle mensual en **Liquidación** (`#/liquidacion`).

**Cómo se consume.** Las horas **facturables** registradas en tickets de la empresa, dentro de la vigencia, se descuentan **en orden de fecha**. Cuando la bolsa se agota, el resto es **excedente**, que se factura aparte. Un registro que cruza el límite se reparte entre bolsa y excedente, y las horas facturables de días sin bolsa también son excedente. El consumo se calcula siempre a partir de los registros (`BagAllocation`), sin guardarlo, así que corregir o borrar horas nunca deja una bolsa desactualizada.

| Endpoint | Quién | Descripción |
| --- | --- | --- |
| `GET /api/bags?companyId=` | Todos (cliente: solo su empresa) | Bolsas con horas compradas, usadas, saldo, excedente, % de uso y estado (vigente, programada o vencida) |
| `POST /api/bags`, `PUT /api/bags/{id}` | INTERNO | `{"companyId":1,"name":"Bolsa noviembre","minutes":2400,"startsOn":"2026-11-01","endsOn":"2026-11-30"}` |
| `GET /api/settlements?companyId=&month=2026-11` | Todos (cliente: solo su empresa) | Liquidación del mes: totales, bolsas y cada hora con su cargo |
| `GET /api/settlements/export.xlsx?companyId=&month=` | Todos (cliente: solo su empresa) | La misma liquidación en Excel (hojas **Resumen** y **Detalle**) |

Reglas (tabla `hour_bags`, migración `V8__hour_bags.sql`):

- Una empresa no puede tener dos bolsas con fechas que se crucen (`409`, indicando con cuál se cruza). Las horas compradas van en tramos de 15 minutos, desde 1 h.
- **Avisos por correo:** al pasar el **80 %** y el **100 %** se avisa una sola vez a los clientes de la empresa y al equipo. Si el consumo vuelve a bajar (horas corregidas o bolsa ampliada), el aviso se rearma.
- El medidor de consumo usa verde, ámbar desde el 80 % y rojo al agotarse, y siempre muestra el estado en texto con un ícono ("Disponible", "Por agotarse", "Agotada"), no solo con el color.
- Como solo el mes en curso acepta cambios de horas, la liquidación de un mes cerrado no cambia después.

## Empresas, usuarios y perfil

Las secciones **Empresas** (`#/empresas`) y **Usuarios** (`#/usuarios`) aparecen solo para el equipo INTERNO. Un cliente no las ve en el menú, y si escribe la dirección ve un aviso de acceso restringido. La API responde `403` en cualquier caso.

| Endpoint | Descripción |
| --- | --- |
| `GET /api/companies` | Empresas con RUC, número de usuarios y tickets activos |
| `POST /api/companies`, `PUT /api/companies/{id}` | Alta y edición; RUC de 11 dígitos que empieza con 10 o 20, único (`409` si se repite) |
| `GET /api/users` | Todas las cuentas, con su estado y los tickets activos que tienen a cargo |
| `POST /api/users`, `PUT /api/users/{id}` | Alta y edición; correo único, y un cliente necesita empresa |
| `PUT /api/users/{id}/status` | Activar o desactivar (`{"active": false}`) |
| `PUT /api/users/{id}/password` | El equipo define una nueva contraseña |
| `PUT /api/profile/password` | Cualquier usuario cambia su propia contraseña con la actual |

Reglas que evitan errores de administración:

- Nadie puede desactivarse a sí mismo ni cambiar su propio rol, así el equipo no se queda sin acceso.
- Un consultor con tickets activos a su cargo no puede desactivarse ni pasar a cliente hasta que se reasignen (`409`, con el número de tickets).
- Una cuenta desactivada (migración `V6__user_active.sql`) no puede iniciar sesión, deja de aparecer como responsable y no recibe correos. Su historial se conserva.
- **La sesión abierta se corta de inmediato:** si una cuenta se desactiva o cambia de rol, su token deja de valer en la siguiente petición, aunque no haya vencido. El backend compara el rol del token con el de la base de datos.
- Las contraseñas deben tener entre 8 y 72 caracteres, con al menos una letra y un número. El formulario propone una contraseña aleatoria, generada con el generador criptográfico del navegador, que el equipo comparte con la persona por un canal seguro. Luego ella puede cambiarla en **Mi perfil** (`#/perfil`).

## Conversación y notas internas

El detalle de cada ticket tiene dos pestañas: **Conversación** e **Historial**. En la conversación, el cliente y el equipo intercambian mensajes (`GET` y `POST /api/tickets/{id}/comments`, cuerpo `{"body": "...", "internal": false}`).

- El equipo INTERNO puede marcar un mensaje como **nota interna**. La API nunca entrega esas notas a un cliente, no aparecen en su historial y no le llegan por correo.
- Un cliente que intenta escribir una nota interna recibe `403`, y otra empresa recibe `404`, igual que con el ticket.
- Cada mensaje público queda en el historial como `COMENTARIO` y avisa por correo a la otra parte: al solicitante y al responsable, o a todo el equipo si el ticket aún no tiene responsable. Una nota interna avisa solo al responsable, o al equipo si no hay responsable.
- Los mensajes se guardan en `ticket_comments` (migración `V5__ticket_comments.sql`).

## Asignación e historial de tickets

| Endpoint | Quién | Descripción |
| --- | --- | --- |
| `GET /api/users/agents` | INTERNO | Usuarios internos que pueden ser responsables |
| `PUT /api/tickets/{id}/assignee` | INTERNO | Cuerpo `{"assigneeId": 2}`; `null` deja el ticket sin responsable |
| `GET /api/tickets/{id}/events` | Todos (cliente: solo su empresa) | Historial cronológico: acción, detalle, autor y fecha |
| `GET /api/tickets?assignee=me` | Todos | Tickets asignados al usuario actual; `assignee=none` lista los que no tienen responsable |

Un CLIENTE que intenta asignar recibe `403`, y asignar a un usuario CLIENTE responde `400`. Asignar al mismo responsable no genera un nuevo evento. La columna `tickets.assignee_id` se crea con la migración `V3__ticket_assignee.sql`.

## Notificaciones por correo

Cada usuario ya tiene un correo (es su usuario de acceso), así que no hace falta un campo nuevo.

| Evento | Quién recibe el correo |
| --- | --- |
| Ticket creado | El solicitante (confirmación) y todo el equipo INTERNO, salvo quien lo creó |
| Estado cambiado | El solicitante y el responsable, salvo quien hizo el cambio |
| Ticket asignado | El nuevo responsable y el solicitante, salvo quien asignó |
| Comentario nuevo | La otra parte de la conversación; las notas internas, solo al equipo |
| Bolsa al 80 % o agotada | Los clientes de la empresa y el equipo interno, una vez por umbral |

Editar el asunto o la descripción no envía correos.

**Cómo funciona.** `TicketService` publica un evento `TicketActivity`. El `NotificationDispatcher` lo procesa recién cuando la transacción se confirma (`@TransactionalEventListener(AFTER_COMMIT)`) y en otro hilo (`@Async`): el usuario no espera al servidor de correo, y si este falla, el cambio del ticket no se pierde. Cada correo queda en la tabla `notifications` (migración `V4__notifications.sql`) con estado `PENDIENTE`, `ENVIADO`, `FALLIDO` u `OMITIDO`. Los fallidos se reintentan cada 2 minutos, hasta 3 intentos. La plantilla `templates/mail/ticket-notification.html` escapa el texto del usuario, así que un asunto no puede inyectar HTML. La métrica `tickets_notifications_total{status}` cuenta los enviados y fallidos. El indicador de salud de correo está desactivado: una caída del SMTP no pone la app en `DOWN`.

| Perfil | Comportamiento por defecto |
| --- | --- |
| `dev` | Envía a Mailpit (`localhost:1025`); bandeja en http://localhost:8025 |
| `demo`, `test`, `prod` | `MAIL_ENABLED=false`: guarda los correos como `OMITIDO` sin contactar ningún servidor |

**Enviar con Gmail (gratis).** Activa la verificación en 2 pasos en la cuenta de Google y crea una *contraseña de aplicación* (Cuenta de Google → Seguridad → Contraseñas de aplicaciones). Luego agrega a `.env`, o a `iniciar-tickets.bat` en producción:

```properties
MAIL_ENABLED=true
MAIL_HOST=smtp.gmail.com
MAIL_PORT=587
MAIL_SMTP_AUTH=true
MAIL_STARTTLS=true
MAIL_USERNAME=tu-cuenta@gmail.com
MAIL_PASSWORD=contraseña-de-aplicación-de-16-letras
MAIL_FROM=tu-cuenta@gmail.com
```

Gmail limita la cantidad de envíos diarios, de sobra para una demostración. Para probar con tu propia bandeja, agrega `DEMO_EXTRA_EMAIL=tu-correo@gmail.com` al `.env`: el modo demo crea un cliente de Andina con ese correo y la contraseña `Demo2026!`. Las cuentas demo usan `@demo.local`, que no existe: para la sustentación define `MAIL_REDIRECT_TO=tu-correo@gmail.com` y todos los correos llegarán a esa bandeja, con el destinatario original indicado en el asunto. Para que el botón del correo abra la app correcta, ajusta `APP_BASE_URL`.

## Exportar tickets a Excel (POI + Guava)

En la bandeja pulsa **Exportar Excel**. El archivo `tickets.xlsx` contiene detalle de tickets y una hoja de resumen por estado y severidad. Respeta los filtros activos, incluye todas las páginas y mantiene los permisos de cada empresa. El máximo predeterminado es 5000 tickets: si se excede, se pide filtrar, sin truncar el archivo.

- Apache POI 5.5.1 crea y permite verificar el `.xlsx`, con cabeceras, filtros, fechas y fórmulas evaluadas.
- Guava 33.7.2-jre agrupa los tickets mediante `Multimaps.index` / `ImmutableListMultimap`, crea una colección inmutable y mide duración con `Stopwatch`.
- Logback registra identificador del actor, número de registros y tiempo de generación en `backend/logs/tickets.log`.

El endpoint autenticado es `GET /api/reports/tickets.xlsx`, con parámetros opcionales `status` y `severity`. Es un reporte operativo; la liquidación de horas sigue pendiente. No se necesitan cambios en las tablas.

Reinicia el backend después de actualizar las dependencias.

## Monitoreo (Actuator, Prometheus y Grafana)

La app publica métricas con Micrometer en `/actuator/prometheus`: tráfico, latencia con histograma para el p95, errores, JVM, CPU, pool de conexiones HikariCP y las métricas propias `tickets_login_attempts_total` y `tickets_notifications_total`. El endpoint exige el usuario `prometheus` con la contraseña de `METRICS_PASSWORD`; si la variable está vacía, las métricas quedan cerradas. `/actuator/health` sigue siendo público.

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
