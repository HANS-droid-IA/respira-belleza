-- =============================================================================
--  RESPIRA BELLEZA · V4 · Página web pública y portal de pacientes
-- -----------------------------------------------------------------------------
--  Equivale a la parte pública de EstéticaPlus (rol CLIENTE): el paciente crea su
--  cuenta desde la web, inicia sesión, reserva citas en línea y las cancela.
--    · "AHOMportal"  cuentas web de pacientes (separadas del personal)
--    · AHOMcuenta.specialty / bio   → sección "Nuestro equipo" de la web
--    · AHOMtratamiento.featured     → tratamientos destacados en el inicio
--    · AHOMcita.source              → 'intranet' o 'web' (reservada en línea)
--    · vistas "AHOMv_reservas_web" y "AHOMv_portal_pacientes"
-- =============================================================================

-- ── 1. Cuentas web de pacientes ──────────────────────────────────────────────
CREATE TABLE "AHOMportal" (
    id               BIGSERIAL    CONSTRAINT pk_ahomportal PRIMARY KEY,
    patient_id       BIGINT       NOT NULL CONSTRAINT uq_ahomportal_paciente UNIQUE
                                  CONSTRAINT fk_ahomportal_paciente REFERENCES "AHOMpaciente"(id),
    email            VARCHAR(120) NOT NULL,
    password_hash    VARCHAR(100) NOT NULL,
    failed_attempts  SMALLINT     NOT NULL DEFAULT 0,
    locked_until     TIMESTAMPTZ,
    last_login_at    TIMESTAMPTZ,
    created_at       TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX uq_ahomportal_email ON "AHOMportal" (lower(email));
COMMENT ON TABLE "AHOMportal" IS 'Cuentas de la página web para pacientes. Nunca tienen acceso a la intranet';
COMMENT ON COLUMN "AHOMportal".locked_until IS 'Tras 5 intentos fallidos la cuenta se bloquea 15 minutos';

-- ── 2. Datos públicos del equipo médico ─────────────────────────────────────
ALTER TABLE "AHOMcuenta"
    ADD COLUMN specialty VARCHAR(80),
    ADD COLUMN bio       VARCHAR(300);
COMMENT ON COLUMN "AHOMcuenta".specialty IS 'Especialidad mostrada en la web (solo médicos)';

-- ── 3. Tratamientos destacados ──────────────────────────────────────────────
ALTER TABLE "AHOMtratamiento" ADD COLUMN featured BOOLEAN NOT NULL DEFAULT FALSE;
UPDATE "AHOMtratamiento" SET featured = TRUE
WHERE name IN ('Evaluación de rinoplastia', 'Rinomodelación con ácido hialurónico', 'Consulta otorrinolaringológica',
               'Endoscopia nasal', 'Toxina botulínica', 'Limpieza facial profunda');

-- ── 4. Origen de la cita ────────────────────────────────────────────────────
ALTER TABLE "AHOMcita"
    ADD COLUMN source VARCHAR(10) NOT NULL DEFAULT 'intranet'
        CONSTRAINT ck_ahomcita_origen CHECK (source IN ('intranet', 'web'));

-- ── 5. Vistas ────────────────────────────────────────────────────────────────
CREATE VIEW "AHOMv_reservas_web" AS
SELECT c.id, c.start_at AS inicio, c.service AS servicio, c.status AS estado,
       p.dni, p.full_name AS paciente, d.full_name AS medico, c.created_at AT TIME ZONE 'America/Lima' AS reservada_el
FROM "AHOMcita" c
JOIN "AHOMpaciente" p ON p.id = c.patient_id
JOIN "AHOMcuenta" d   ON d.id = c.doctor_id
WHERE c.source = 'web' ORDER BY c.start_at DESC;

CREATE VIEW "AHOMv_portal_pacientes" AS
SELECT w.id, p.dni, p.full_name AS paciente, w.email,
       w.created_at AT TIME ZONE 'America/Lima'    AS registrado_el,
       w.last_login_at AT TIME ZONE 'America/Lima' AS ultimo_ingreso,
       (w.locked_until > now())                    AS bloqueada,
       (SELECT count(*) FROM "AHOMcita" c WHERE c.patient_id = p.id AND c.source = 'web') AS reservas_web
FROM "AHOMportal" w JOIN "AHOMpaciente" p ON p.id = w.patient_id
ORDER BY w.created_at DESC;
