# 🌿 Respira Belleza · Sistema de gestión clínica

Sistema web para clínicas de **rinoplastia y otorrinolaringología**: historiales médicos con
adjuntos, agenda tipo calendario, control de horario con horas extra, almacén con kardex,
usuarios por roles jerárquicos y bitácora de auditoría.

**Tecnología:** Java 21+ · Spring Boot 4.1 · Spring Security · PostgreSQL 14+ · Flyway · Maven.

---

## 1. Instalación en Windows (doble clic)

1. Descomprime la carpeta, por ejemplo en `Documentos\respira-belleza`.
2. Doble clic en **`INSTALAR.bat`**. El instalador:
   - busca un **JDK 21+** (si no hay, instala Eclipse Temurin 21);
   - busca **PostgreSQL** (si no hay, instala PostgreSQL 18; Windows pedirá permiso de administrador);
   - crea la base **`AHOMcuenta`** y un usuario propio `respira_app` con **clave aleatoria**;
   - genera `config\application.properties` con las claves de **esta** instalación;
   - compila con el Maven Wrapper (no hace falta instalar Maven) y crea el acceso directo.
3. Se abre el navegador en **http://localhost:8080**.
   Usuario `gerente`, contraseña `Respira2026` (datos de demostración).

Para usarlo otro día: ícono **Respira Belleza** del Escritorio (o `INICIAR.bat`).

### Actualizar
Reemplaza el código por la versión nueva y vuelve a ejecutar `INSTALAR.bat`.
La base de datos y `config\` **no se tocan**; Flyway aplica automáticamente los cambios
de estructura (`V2__...sql`, `V3__...sql`) sin perder información.

### Instalación real (sin datos de demostración)
Antes del primer arranque, en `config\application.properties` cambia `app.demo-data=false`.
Se creará solo el usuario `gerente` con contraseña temporal (`app.initial-password`),
que deberá cambiarse al entrar.

---

## 2. Desarrollo (IntelliJ IDEA)

`File → Open` → carpeta del proyecto (se detecta como proyecto Maven). Ejecuta
`RespiraBellezaApplication`. Necesitas PostgreSQL local y la configuración en
`config/application.properties` (o variables `DB_URL`, `DB_USER`, `DB_PASSWORD`, `JWT_SECRET`).

```bash
./mvnw clean package            # compila -> target/respira-belleza.jar
java -jar target/respira-belleza.jar
```

---

## 3. Roles y permisos

`Gerente (5) > Administrador (4) > Médico (3) > Enfermera (2) > Recepcionista (1)` —
cada usuario solo gestiona a quienes tienen **nivel inferior**.

| Función | Gerente | Admin | Médico | Enfermera | Recepción |
|---|:-:|:-:|:-:|:-:|:-:|
| Crear / quitar usuarios | ✅ | ✅ | | | |
| Aprobar recuperación de contraseña | ✅ | | | | |
| Marcar ingreso / salida | ✅ | ✅ | ✅ | ✅ | ✅ |
| Horas extra y correcciones | ✅ | ✅ | | | |
| Ver historiales médicos | ✅ | — | ✅ | ✅ | ✅ |
| Subir historiales | ✅ | | ✅ | | |
| Crear / mover / quitar citas | ✅ | | | | ✅ |
| Estado de cita | ✅ | | ✅ (su agenda) | | ✅ |
| Inventario: consumo | ✅ | ✅ | ✅ | ✅ | |
| Inventario: productos, entradas, ajustes | ✅ | ✅ | | | |
| Auditoría | ✅ | ✅ | | | |

Se define en `config/Roles.java`; cada endpoint exige su permiso con `@PreAuthorize`.

---

## 4. Seguridad

- Al **4.º intento** fallido de contraseña la cuenta se bloquea y se ofrece recuperarla:
  **por correo** (enlace de un solo uso, 15 min, solo se guarda su hash SHA-256) o
  **con permiso del gerente** (contraseña temporal que se debe cambiar al entrar).
- BCrypt (factor 12), política de contraseñas, JWT HS256 con secreto por instalación.
- Cada petición revalida al usuario en la base: si se desactiva o bloquea, su sesión cae al instante.
- Límite de peticiones por IP en login/recuperación; CSP estricta y cabeceras de seguridad.
- SQL 100 % parametrizado y actualizaciones con lista blanca de columnas.
- Adjuntos: solo PDF/JPG/PNG ≤ 10 MB, verificación de firma binaria, nombre aleatorio,
  descarga solo autenticada y auditada.
- Integridad en PostgreSQL: **restricción de exclusión** que impide citas cruzadas del
  mismo médico; una sola jornada abierta por persona; stock nunca negativo.

---

## 5. Arquitectura y patrones

Organización **por funcionalidad** (package-by-feature) y en capas:
`Controller → Service → Repository → PostgreSQL`.

```
src/main/java/pe/respirabelleza/
├── config/        AppProperties (Configuration Object) · Roles (RBAC) · SecurityConfig
├── security/      JwtService · JwtAuthenticationFilter / AuthRateLimitFilter (Chain of Responsibility)
├── common/        AppException + ApiExceptionHandler · Body · Rows (RowMapper) · ClinicClock
├── audit/         DomainEvents + AuditListener (Observer)
├── auth/          AuthService · MailService (Adapter) · recovery/ (Strategy + Context)
├── user/  attendance/  clinical/  appointment/  inventory/
├── dashboard/     DashboardService (Facade)
└── bootstrap/     InitialDataLoader
src/main/resources/
├── application.yml
├── db/migration/  V1__esquema_inicial.sql · V2__consultas_vistas.sql (Flyway)
└── static/        Frontend (HTML/CSS/JS, agenda tipo Google Calendar)
```

---

## 6. Base de datos `AHOMcuenta` (nomenclatura AHOM)

| Tabla | Contenido | En la web |
|---|---|---|
| `"AHOMrol"` | Roles y nivel jerárquico | Roles de Usuarios |
| `"AHOMcuenta"` | Cuentas del personal (contraseñas BCrypt) | Usuarios |
| `"AHOMpaciente"` | Pacientes | Pacientes e historiales |
| `"AHOMconsulta"` | Historial médico (diagnóstico, tratamiento, adjunto) | Historial del paciente |
| `"AHOMcita"` | Agenda (sin cruces por médico) | Citas |
| `"AHOMasistencia"` | Ingresos, salidas y horas extra | Mi asistencia / Horas extra |
| `"AHOMproducto"` | Almacén (500 productos de demostración) | Inventario |
| `"AHOMmovimiento"` | Kardex | Inventario → Kardex |
| `"AHOMauditoria"` | Bitácora de seguridad | Auditoría |
| `"AHOMrecuperacion"`, `"AHOMtoken"` | Recuperación de contraseñas | Recuperaciones |
| `"AHOMversion"` | Historial de migraciones (Flyway) | — |

Las columnas usan los mismos nombres que los campos de la web (`full_name`, `start_at`,
`stock`...). Los nombres de tabla llevan comillas dobles en SQL por las mayúsculas.

**Consultas SQL listas (vistas `AHOMv_*`):** `AHOMv_citas_hoy`, `AHOMv_agenda_semana`,
`AHOMv_productividad_medico`, `AHOMv_servicios_ranking`, `AHOMv_pacientes_resumen`,
`AHOMv_stock_bajo`, `AHOMv_productos_por_vencer`, `AHOMv_inventario_por_categoria`,
`AHOMv_kardex`, `AHOMv_horas_extra_mes`, `AHOMv_personal`, `AHOMv_auditoria_seguridad`.
Más ejemplos en `database/consultas-utiles.sql`.

**Datos de demostración** (primera ejecución con `app.demo-data=true`): 20 cuentas, 200
pacientes, 500 productos con kardex, ~2 000 citas (±30 días), ~900 consultas médicas y la
asistencia del último mes. Contraseña de todas las cuentas: `Respira2026`.

## 7. Correo de recuperación (opcional)
En `config\application.properties` descomenta `spring.mail.*` (Gmail con *contraseña de
aplicación* o Brevo, 300 correos/día gratis). Sin SMTP, el enlace aparece en la ventana del servidor.

## 8. Respaldos
Con pgAdmin o:
`"C:\Program Files\PostgreSQL\18\bin\pg_dump" -U postgres -Fc AHOMcuenta > respaldo.dump`
y copia también la carpeta `uploads\` (adjuntos de historiales).


---

## Fusión con EstéticaPlus (proyecto de IntelliJ)

Este proyecto reemplaza al antiguo **EstéticaPlus** (Spring Boot 3 + JPA + MySQL) y conserva
sus módulos y patrones de diseño, ahora sobre **PostgreSQL `AHOMcuenta`** y con la marca
Respira Belleza. El código original de EstéticaPlus quedó respaldado en
`Downloads\EsteticaPlus\respaldo_EsteticaPlus_MySQL`.

### Qué se trajo de EstéticaPlus

| Módulo | Dónde está ahora | Tabla(s) AHOM |
|---|---|---|
| Ventas (punto de venta, verificar, anular) | `sales/` · menú *Punto de venta* y *Ventas* | `"AHOMventa"`, `"AHOMdetalle"` |
| Comprobante TEXTO / HTML | `sales/receipt/` | — |
| Tratamientos | `treatment/` · menú *Tratamientos* (y lista de servicios de la agenda) | `"AHOMtratamiento"` |
| Catálogo en árbol | `catalog/` · menú *Catálogo* | `"AHOMcategoria"` |
| Reportes + CSV | `report/` · menú *Reportes* | vistas `AHOMv_ventas_*` |
| Consulta de DNI | `identity/` · botón *🔎 DNI* al registrar pacientes | — |
| Notificaciones (log o correo) | `notification/` | — |
| Rol **vendedor** | `config/Roles.java` | `"AHOMrol"` |

### Patrones de diseño (todos comentados en el código)

Verificación: EstéticaPlus declaraba **9 patrones** (Singleton, Prototype, Factory Method, Abstract Factory,
Builder, Adapter, Facade, Decorator, Composite). Los 9 están en este proyecto, más Strategy, Observer,
Repository y Chain of Responsibility.

| Patrón | Clase(s) |
|---|---|
| Singleton | `AuditListener` (bean singleton de Spring; cada registro en transacción `REQUIRES_NEW`) |
| Builder | `ComprobanteBuilder`, `ComprobanteVentaBuilder`, `ComprobanteAnulacionBuilder`, `ComprobanteDirector` |
| Factory Method | `GeneradorComprobanteFactory` → `GeneradorComprobanteTexto` / `GeneradorComprobanteHtml` |
| Abstract Factory | `CanalNotificacionFactory` → `EmailCanalFactory` / `InternoCanalFactory` |
| Prototype | `BorradorVenta` (alcance prototype) y `ConfiguracionReporte` / `PlantillasReporte` (clonación) |
| Facade | `VentaFacade` (venta completa en una transacción) y `DashboardService` |
| Decorator | `RegistroVentaService` ← `AuditoriaVentaDecorator` ← `NotificacionVentaDecorator` (`DecoratorConfig`) |
| Composite | `ElementoCatalogo`, `CategoriaCatalogo`, `ProductoCatalogo` |
| Adapter | `ConsultaIdentidadPort` → `ProveedorDniPruebasAdapter` / `ProveedorDniHttpAdapter`; `MailService` |
| Strategy | `RecoveryStrategy` (recuperación por correo o por gerente) y `PoliticaReserva` → `PoliticaReservaClinica` (reglas de reserva web) |
| Observer | `DomainEvents` + `AuditListener` |
| Repository | `*Repository` |
| Chain of Responsibility | filtros de seguridad (`AuthRateLimitFilter`, `JwtAuthenticationFilter`) |

### Usuarios de ventas (contraseña `Respira2026`)

`vendedor`, `vend.maria`, `vend.carlos` — además de todos los usuarios de la clínica.

### Ejecutar desde IntelliJ

1. Abrir la carpeta del proyecto; IntelliJ detecta el `pom.xml` (Maven) y la configuración
   **Respira Belleza** (carpeta `.run`).
2. Pulsar ▶ *Run*. La aplicación usa `config/application.properties` (conexión a `AHOMcuenta`).
3. Abrir http://localhost:8080.

En la primera ejecución Flyway crea las tablas (V1, V2, V3) y se cargan los datos de demostración.


---

## Página web pública (como EstéticaPlus)

| Dirección | Qué es |
|---|---|
| `/` | Inicio: especialidades, tratamientos destacados, nosotros, reserva en 4 pasos, productos, equipo, preguntas y contacto |
| `/tratamientos` | Tratamientos con precio, duración e indicaciones, filtrables por área |
| `/productos` | Catálogo con precio y disponibilidad (nunca costo ni stock exacto) |
| `/mi-cuenta` | Pacientes: crear cuenta, iniciar sesión, **reservar cita en línea**, ver y cancelar sus citas |
| `/intranet/` | Sistema del personal (antes estaba en `/`) |

- Todo lo que muestra la web sale de PostgreSQL `AHOMcuenta` (`/api/public/**`), así web y base coinciden.
- Cuentas de pacientes: tabla `"AHOMportal"`. Bloqueo de 15 minutos al 4.º intento fallido.
- Un token de paciente **solo** sirve en `/api/portal/**`; el del personal no sirve en el portal (separación estricta).
- Las reservas web se guardan en `"AHOMcita"` con `source = 'web'` y aparecen al instante en la agenda del médico.
  La restricción de exclusión de PostgreSQL impide que dos personas tomen el mismo horario.
- Si el DNI ya es paciente, la cuenta solo se vincula usando el correo registrado en recepción (protege el historial).
- Datos de contacto de la web: `comercial.direccion`, `comercial.telefono`, `comercial.correo`
  en `config/application.properties`.
- Paciente de prueba: el primer paciente demo con correo (se muestra en la consola al arrancar), contraseña `Respira2026`.

---

## Mejoras (V5): DNI, avisos, bloqueo, duplicados, roles y presentaciones

| Requerimiento | Cómo funciona |
|---|---|
| **Autocompletado por DNI** | Al escribir 8 dígitos en pacientes, usuarios o el registro web se completa el **nombre**. Botón **🎲 DNI aleatorio** asigna un DNI libre. Con el proveedor de pruebas el nombre es ficticio pero siempre el mismo para un DNI. |
| **Bienvenida** | Al registrarse un paciente (web) o crear un usuario (intranet) aparece un mensaje de bienvenida y se envía por correo. |
| **Confirmación de citas** | Cada reserva (web o intranet) envía la confirmación con fecha, hora, especialista, indicaciones y **acciones disponibles** (ver, cancelar hasta 2 h antes, reprogramar, Google Calendar). También se avisa al cancelar. |
| **Bloqueo** | La cuenta se bloquea **al 4.º intento fallido** (`app.max-login-attempts: 4`), en la intranet y en la web. |
| **Perfiles duplicados** | Mensaje claro y campo resaltado si el usuario, correo, DNI o celular ya existen. |
| **Roles** | El **gerente** asigna o cambia el rol de cualquier usuario (nuevo o antiguo, incluso otros gerentes); el **administrador**, de todos menos gerentes. Siempre queda al menos un gerente activo. Cambio en un clic en la columna **Rol**. |
| **Presentaciones (PPT)** | Menú **Documentos y PPT**: portada real del PPTX, número de diapositivas, visor diapositiva por diapositiva (← →), descarga. Los historiales aceptan PPT/PPTX/Word/Excel con la misma vista. Las marcadas «🌐 En la web» se publican en `/recursos`. |

### Activar el correo real (Gmail)

1. En tu cuenta de Google activa la verificación en dos pasos y crea una **contraseña de aplicación**
   (Cuenta de Google → Seguridad → Contraseñas de aplicaciones).
2. Agrega en `config/application.properties` (escribe tú la contraseña, no la compartas):
   ```properties
   spring.mail.host=smtp.gmail.com
   spring.mail.port=587
   spring.mail.username=tucorreo@gmail.com
   spring.mail.password=xxxx xxxx xxxx xxxx
   spring.mail.properties.mail.smtp.auth=true
   spring.mail.properties.mail.smtp.starttls.enable=true
   app.mail-from=Respira Belleza <tucorreo@gmail.com>
   ```
3. Reinicia. En **Notificaciones** el canal correo pasa de «Modo demostración» a «Activo».

Sin SMTP todo funciona en **modo demostración**: los mensajes se guardan en `"AHOMnotificacion"`
y se ven en la intranet (Notificaciones) y en «Mis avisos» del paciente, pero no salen a internet.

---

## V6: Evaluación para rinoplastia y DNI con RENIEC (Decolecta)

**Evaluación para rinoplastia** (formato `FORMATO_RINO_RESPIRA_2026`): en *Pacientes e historiales → Abrir*
aparece «📋 Evaluación para rinoplastia → + Nueva evaluación». Son las 16 secciones del formato (afiliación,
familiar con autocompletado por DNI, signos vitales con IMC, antecedentes, procedimiento, anestesia, cobertura,
filtros de seguridad, programación, pagos, características nasales, aspectos médicos con áreas I–V y esquema,
plan quirúrgico, riesgos, precio con validez de 6 meses y requisitos). Al guardar se crea un historial con el
resumen; «Ver ficha completa» permite editarla e **imprimirla / guardarla en PDF** con el mismo diseño.
El Word original queda en *Documentos y PPT → Formatos clínicos*. Tabla `"AHOMevaluacion_rino"`,
vista `"AHOMv_evaluaciones_rino"`.

**DNI real**: proveedor Decolecta (`https://api.decolecta.com/v1/reniec/dni?numero={dni}`). Se activa en
`config/application.properties` (el token solo va ahí, nunca en el código):
```properties
reniec.proveedor=http
reniec.url-template=https://api.decolecta.com/v1/reniec/dni?numero={dni}
reniec.token=TU_TOKEN
reniec.nombre-proveedor=RENIEC vía Decolecta
reniec.publico=true    # autocompletar también en el registro de la página web (máx. 6 consultas/min por IP)
```
Con el proveedor real el botón 🎲 «DNI aleatorio» se oculta: un número inventado podría ser el DNI de una persona real.

---

## V7: Código de recuperación por correo (Brevo)

Al **4.º intento fallido** la cuenta se bloquea y se envía **automáticamente un código de 6 dígitos** al correo
registrado (intranet y web de pacientes). En la misma pantalla se escribe el código y la nueva contraseña; la
cuenta queda desbloqueada. También: «Recuperar contraseña → Por correo» (intranet) y «¿Olvidaste tu contraseña?»
(web). Seguridad: el código vence en 15 min, sirve una vez, máx. 5 intentos (luego se anula), solo se guarda su
hash, máx. 1 envío por minuto y 5 por hora por cuenta. Tabla `"AHOMcodigo_recuperacion"`.

Correo con **Brevo** en `config/application.properties`:
```properties
spring.mail.host=smtp-relay.brevo.com
spring.mail.port=587
spring.mail.username=<login SMTP de Brevo, xxx@smtp-brevo.com>
spring.mail.password=<clave SMTP de Brevo>
spring.mail.properties.mail.smtp.auth=true
spring.mail.properties.mail.smtp.starttls.enable=true
app.mail-from=Respira Belleza <remitente-verificado@tudominio.com>
```
El remitente (`app.mail-from`) debe ser un correo **verificado en Brevo** (Senders, Domains & Dedicated IPs);
el login `xxx@smtp-brevo.com` no sirve como remitente.

---

## V8–V9: Avisos solo por correo

La integración con WhatsApp se retiró (V9 elimina sus registros y deja el canal solo en `email` / `interno`).
Todos los avisos (bienvenida, confirmación y cancelación de citas, códigos de recuperación) salen **por correo**
con Brevo. Sin duplicados (índices únicos de V8) y con reintento de los que fallan.

**Verificar:** intranet → *Notificaciones* → **«✉️ Verificar correo»**: comprueba la conexión y la clave SMTP,
muestra el remitente y envía un **correo de prueba**. Requisito: `app.mail-from` debe ser un correo verificado
en Brevo (*Senders*).
