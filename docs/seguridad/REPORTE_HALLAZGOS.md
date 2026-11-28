# Reporte de hallazgos de seguridad · Sistema de tickets

| Dato | Detalle |
| --- | --- |
| Aplicación | TechConsulting Perú · Sistema de tickets (Spring Boot 3.5 + React) |
| Versión evaluada | Rama `main` en `c272235` (antes) y rama `security/login-hardening` (después) |
| Fecha | 2026-11-19 |
| Entorno | Local, perfil `demo` (H2 en memoria), `http://127.0.0.1` |
| Marco de referencia | OWASP Top 10 (2021) |
| Taller | S14 · Pruebas de seguridad aplicadas |

## 1. Alcance y metodología

Se evaluó la API REST (`/api/auth`, `/api/tickets`, `/api/companies`, `/api/reports`, `/api/health`) con las cuentas de demostración de los dos roles (`INTERNO` y `CLIENTE`).

1. **Revisión de código** de la configuración de seguridad, el login, los controladores y el manejo de errores.
2. **Pruebas dinámicas manuales** con `curl`, equivalentes al uso de Burp Repeater: se ejecutó el mismo guion de once pruebas contra la versión anterior (puerto 8081) y la corregida (puerto 8082) para comparar el antes y el después.
3. **Pruebas automatizadas** que fijan cada corrección (`LoginAttemptServiceTest`, `LoginProtectionApiTest`, `SecurityHeadersApiTest` y casos nuevos en `TicketControllerTest`). Suite completa: 79 pruebas en verde.
4. **Escaneo con OWASP ZAP y Burp Suite**: pendiente de ejecutar por el equipo; el procedimiento está en la sección 5.

## 2. Resumen ejecutivo

| ID | Hallazgo | OWASP | Criticidad | Estado |
| --- | --- | --- | --- | --- |
| SEC-2026-001 | Login sin límite de intentos (fuerza bruta) | A07 | ALTO | Corregido |
| SEC-2026-002 | Cabeceras de seguridad HTTP incompletas | A05 | MEDIO | Corregido |
| SEC-2026-003 | Configuración CORS ignorada por un nombre de bean incorrecto | A05 | BAJO | Corregido |
| SEC-2026-004 | Errores del cliente (404, 405, 415) devueltos como 500 | A05 / A09 | BAJO | Corregido |
| SEC-2026-005 | JWT sin revocación antes de su expiración | A07 | BAJO | Aceptado |
| SEC-2026-006 | Contador de intentos en memoria de una sola instancia | A07 | INFORMATIVO | Aceptado |
| SEC-2026-007 | HSTS sin efecto mientras la app sirva solo HTTP | A02 | INFORMATIVO | Pendiente (despliegue) |
| SEC-2026-008 | Contraseña de las cuentas demo publicada en el README | A07 | INFORMATIVO | Aceptado |

No se encontraron vulnerabilidades críticas. Los controles de inyección SQL, control de acceso y criptografía de contraseñas resistieron las pruebas (sección 4).

## 3. Detalle de hallazgos

### SEC-2026-001 · Login sin límite de intentos

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A07:2021 · Identification and Authentication Failures |
| Criticidad | ALTO |
| Endpoint | `POST /api/auth/login` (`email`, `password`) |
| Herramienta | `curl` (equivalente a Burp Intruder) |
| Payload | Siete contraseñas incorrectas seguidas para `otrocliente@demo.local` |
| Impacto | Un atacante podía probar contraseñas sin restricción hasta adivinar la de un cliente o del personal interno. |
| Evidencia (antes) | `401 401 401 401 401 401 401` y luego `200` con la contraseña correcta. |
| Evidencia (después) | `401 401 401 401 401 429 429`; con la contraseña correcta responde `429`, `Retry-After: 900` y el mensaje "Demasiados intentos fallidos. Intenta nuevamente en 15 minutos." |
| Corrección | `LoginAttemptService` bloquea 15 minutos tras 5 fallos de una cuenta o 20 desde una IP. Las cuentas inexistentes se tratan igual que las reales para no revelar cuáles existen. Un login correcto reinicia el contador de la cuenta, pero no el de la IP. Se usa la IP del socket y no `X-Forwarded-For`, que el cliente puede falsificar. |
| Pruebas | `LoginAttemptServiceTest` (9 casos) y `LoginProtectionApiTest` (5 casos). |

### SEC-2026-002 · Cabeceras de seguridad HTTP incompletas

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A05:2021 · Security Misconfiguration |
| Criticidad | MEDIO |
| Endpoint | Todas las respuestas (verificado en `GET /api/health` y en respuestas `401`) |
| Herramienta | `curl -D -` (equivalente a la alerta pasiva de ZAP) |
| Impacto | Sin `Content-Security-Policy` el navegador no tiene una segunda barrera frente a XSS cuando el frontend se sirva desde el mismo origen (taller S30). Sin `Referrer-Policy` la URL puede filtrarse a sitios externos. |
| Evidencia (antes) | Solo `X-Content-Type-Options`, `X-XSS-Protection: 0`, `Cache-Control` y `X-Frame-Options: DENY`. |
| Evidencia (después) | Se agregan `Content-Security-Policy: default-src 'self'; object-src 'none'; base-uri 'self'; form-action 'self'; frame-ancestors 'none'`, `Referrer-Policy: no-referrer` y `Permissions-Policy: camera=(), microphone=(), geolocation=(), payment=()`. `Strict-Transport-Security` queda configurado para HTTPS. |
| Corrección | Bloque `headers(...)` en `SecurityConfig`. |
| Pruebas | `SecurityHeadersApiTest` (5 casos). |

### SEC-2026-003 · Configuración CORS ignorada

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A05:2021 · Security Misconfiguration |
| Criticidad | BAJO |
| Endpoint | Preflight `OPTIONS /api/**` |
| Herramienta | `curl -X OPTIONS` con cabecera `Origin` |
| Impacto | Spring Security solo usa la configuración CORS si el bean se llama `corsConfigurationSource`; el bean se llamaba `cors`, así que la variable `CORS_ORIGIN` no tenía efecto. El resultado era restrictivo (se rechazaba todo origen), pero la configuración declarada no era la aplicada, y cualquier cambio futuro sobre ella habría sido engañoso. |
| Evidencia (antes) | `http://localhost:5173` → `403` y `https://evil.example` → `403`. |
| Evidencia (después) | `http://localhost:5173` → `200` con `Access-Control-Allow-Origin: http://localhost:5173`; `https://evil.example` → `403`. |
| Corrección | Se renombró el bean a `corsConfigurationSource`. |
| Pruebas | `SecurityHeadersApiTest.corsPreflightAllowsConfiguredFrontendOrigin` y `corsPreflightRejectsUnknownOrigin`. |

### SEC-2026-004 · Errores del cliente devueltos como 500

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A05:2021 · Security Misconfiguration / A09:2021 · Security Logging and Monitoring Failures |
| Criticidad | BAJO |
| Endpoint | Cualquier ruta inexistente (`GET /api/nada`), método no soportado (`DELETE` o `PATCH /api/tickets/1`) o tipo de contenido no soportado (`POST /api/tickets` con `text/plain`) |
| Herramienta | `curl` |
| Impacto | No se filtraba información (el mensaje era genérico), pero cada sondeo de un escáner quedaba registrado como "Error inesperado" de nivel ERROR. Eso esconde fallas reales entre el ruido y hace que ZAP marque errores de aplicación. |
| Evidencia (antes) | Las tres peticiones responden `500` con "No se pudo completar la operación". |
| Corrección | `ApiErrorHandler` conserva el código 4xx de las excepciones de Spring MVC (`404`, `405` con cabecera `Allow`, `415`) con un mensaje genérico, y solo registra como ERROR las fallas reales. |
| Pruebas | `TicketControllerTest` (3 casos nuevos). |

### SEC-2026-005 · JWT sin revocación

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A07:2021 |
| Criticidad | BAJO |
| Descripción | Al cerrar sesión se descarta el token en el navegador, pero un token copiado sigue siendo válido hasta su expiración (1 hora). |
| Decisión | Aceptado para este incremento: la vigencia es corta y el token se guarda solo en memoria (no en `localStorage`). Si se requiere revocación, agregar una lista de tokens revocados o reducir la vigencia con un token de refresco. |

### SEC-2026-006 · Contador de intentos en memoria

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A07:2021 |
| Criticidad | INFORMATIVO |
| Descripción | Los contadores viven en la memoria del proceso: se reinician al reiniciar la app y no se comparten si se despliegan varias instancias. Para acotar la memoria se guardan como máximo 100 000 claves. |
| Decisión | Aceptado: el despliegue previsto (taller S30) es un único JAR. Con varias instancias habría que mover los contadores a Redis o a la base de datos. |

### SEC-2026-007 · HSTS sin efecto sobre HTTP

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A02:2021 · Cryptographic Failures |
| Criticidad | INFORMATIVO |
| Descripción | La cabecera `Strict-Transport-Security` ya está configurada, pero el navegador solo la acepta sobre HTTPS, y hoy la app escucha HTTP en `127.0.0.1`. |
| Decisión | Pendiente para el despliegue: publicar detrás de HTTPS (proxy inverso o certificado en Tomcat) antes de exponer la app fuera de la máquina local. |

### SEC-2026-008 · Contraseña demo publicada

| Campo | Detalle |
| --- | --- |
| Clasificación | OWASP A07:2021 |
| Criticidad | INFORMATIVO |
| Descripción | El README documenta la contraseña `Demo2026!` de las cuentas de demostración. |
| Decisión | Aceptado: esas cuentas solo se crean con `app.demo.enabled=true` (perfiles `demo` y `test`), y el valor por defecto en `application.yml` es `false`. Verificar en el despliegue que el perfil `demo` no esté activo. |

## 4. Controles verificados sin hallazgos

| Prueba | Resultado observado | Por qué resiste |
| --- | --- | --- |
| Inyección SQL en login (`admin' OR '1'='1`, `cliente@demo.local'--`) | `400` por formato de correo inválido | Validación `@Email` y consultas JPA parametrizadas; no hay SQL concatenado. |
| Inyección SQL con correo de formato válido (`x'or'1'='1@demo.local`) | `401` "Credenciales incorrectas" | El valor viaja como parámetro, nunca como parte de la consulta. |
| IDOR: un cliente pide un ticket de otra empresa (`GET /api/tickets/3`) | `404` | `TicketService` filtra por la empresa del usuario y responde 404 para no revelar que el ticket existe. |
| Escalamiento de rol: un cliente pide `GET /api/companies` | `403` | Regla `hasRole("INTERNO")` en `SecurityConfig`. |
| JWT con firma alterada o sin token | `401` | Firma HS256 validada, con el emisor verificado. |
| JSON roto o tipo inválido | `400` "Solicitud inválida", sin stack trace | `include-stacktrace: never` y manejador de errores con mensajes genéricos. |
| Asignación masiva: `companyId` ajeno o campo `status` extra | `403` y `400` | Regla de empresa por rol y `fail-on-unknown-properties: true`. |
| Rutas sensibles (`/actuator`, `/h2-console`, `/swagger-ui.html`, `/v3/api-docs`) | `401` | No están expuestas, y toda ruta no pública exige autenticación. |
| Almacenamiento de contraseñas | BCrypt con costo 12 | Además, se compara contra un hash ficticio cuando el usuario no existe, para que el tiempo de respuesta no revele qué cuentas existen. |
| CSRF | No aplica | La API es stateless y usa `Authorization: Bearer`, sin cookies de sesión. |
| Inyección de fórmulas en el Excel | Texto escapado | Cubierto por `TicketReportApiTest.userTextIsNotWrittenAsExcelFormula`. |

## 5. Escaneo con OWASP ZAP y Burp Suite (pendiente del equipo)

Este reporte no incluye resultados de ZAP ni de Burp: esas herramientas no estaban instaladas en el equipo donde se hicieron las pruebas. Para completar la evidencia del taller:

1. Levantar la app corregida: `cd backend` y `./mvnw spring-boot:run -Dspring-boot.run.profiles=demo`.
2. **ZAP**: configurar el proxy en `127.0.0.1:8090` (para no chocar con el 8080 de la app), iniciar sesión desde el frontend o importar las peticiones, y ejecutar *Spider* y luego *Active Scan* sobre `http://127.0.0.1:8080/api`. Exportar el reporte HTML.
3. **Burp Suite**: interceptar `POST /api/auth/login`, enviarlo a *Intruder* con una lista de 10 contraseñas y capturar el cambio de `401` a `429` (evidencia de SEC-2026-001). En *Repeater*, cambiar el id de `GET /api/tickets/{id}` por uno de otra empresa y capturar el `404` (control IDOR).
4. Completar esta tabla con cada alerta de ZAP y mapearla a un ID existente o a uno nuevo (SEC-2026-009 en adelante):

| Alerta de ZAP | Riesgo ZAP | URL | ID asociado | Acción |
| --- | --- | --- | --- | --- |
| | | | | |

Hallazgos esperados ya resueltos: *CSP Header Not Set*, *Missing Anti-clickjacking Header* y *Application Error Disclosure* por respuestas 500. *Absence of Anti-CSRF Tokens* no aplica a una API con token Bearer.
