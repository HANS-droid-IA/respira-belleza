-- =============================================================================
--  RESPIRA BELLEZA · V5 · DNI del personal, notificaciones y presentaciones
-- -----------------------------------------------------------------------------
--  · AHOMcuenta.dni                  → autocompletar el nombre del personal por DNI
--  · "AHOMnotificacion"              → bitácora de avisos (bienvenida, confirmación y
--                                      cancelación de citas) por correo o WhatsApp
--  · "AHOMdocumento"                 → biblioteca de presentaciones (PPT/PPTX), PDF y
--                                      documentos; visibles para el personal o publicados
--                                      en la página web
--  · AHOMconsulta.file_mime ampliado → los historiales aceptan PPT/PPTX/DOCX/XLSX
--  · vistas "AHOMv_notificaciones" y "AHOMv_documentos"
-- =============================================================================

-- ── 1. DNI del personal ──────────────────────────────────────────────────────
ALTER TABLE "AHOMcuenta"
    ADD COLUMN dni VARCHAR(8)
        CONSTRAINT ck_ahomcuenta_dni CHECK (dni IS NULL OR dni ~ '^[0-9]{8}$');
CREATE UNIQUE INDEX uq_ahomcuenta_dni ON "AHOMcuenta" (dni) WHERE dni IS NOT NULL;
COMMENT ON COLUMN "AHOMcuenta".dni IS 'DNI del trabajador (opcional, único). Permite autocompletar el nombre';

-- ── 2. Notificaciones ───────────────────────────────────────────────────────
CREATE TABLE "AHOMnotificacion" (
    id              BIGSERIAL    CONSTRAINT pk_ahomnotificacion PRIMARY KEY,
    patient_id      BIGINT       CONSTRAINT fk_ahomnotificacion_paciente REFERENCES "AHOMpaciente"(id),
    account_id      BIGINT       CONSTRAINT fk_ahomnotificacion_cuenta REFERENCES "AHOMcuenta"(id),
    appointment_id  BIGINT       CONSTRAINT fk_ahomnotificacion_cita REFERENCES "AHOMcita"(id),
    kind            VARCHAR(20)  NOT NULL
                    CONSTRAINT ck_ahomnotificacion_tipo CHECK (kind IN ('bienvenida', 'cita_confirmada', 'cita_cancelada')),
    channel         VARCHAR(10)  NOT NULL
                    CONSTRAINT ck_ahomnotificacion_canal CHECK (channel IN ('email', 'whatsapp', 'interno')),
    destination     VARCHAR(120),
    subject         VARCHAR(150) NOT NULL,
    body            TEXT         NOT NULL,
    status          VARCHAR(10)  NOT NULL DEFAULT 'pendiente'
                    CONSTRAINT ck_ahomnotificacion_estado CHECK (status IN ('pendiente', 'enviado', 'simulado', 'error')),
    error           VARCHAR(300),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    sent_at         TIMESTAMPTZ
);
CREATE INDEX ix_ahomnotificacion_paciente ON "AHOMnotificacion" (patient_id, created_at DESC);
CREATE INDEX ix_ahomnotificacion_fecha ON "AHOMnotificacion" (created_at DESC);
COMMENT ON TABLE "AHOMnotificacion" IS 'Avisos enviados. status=simulado: el canal no tiene credenciales (modo demostración)';

-- ── 3. Biblioteca de documentos y presentaciones ────────────────────────────
CREATE TABLE "AHOMdocumento" (
    id            BIGSERIAL    CONSTRAINT pk_ahomdocumento PRIMARY KEY,
    title         VARCHAR(150) NOT NULL,
    description   VARCHAR(500),
    category      VARCHAR(40)  NOT NULL DEFAULT 'General',
    audience      VARCHAR(10)  NOT NULL DEFAULT 'personal'
                  CONSTRAINT ck_ahomdocumento_publico CHECK (audience IN ('personal', 'publico')),
    file_path     VARCHAR(80)  NOT NULL,
    file_name     VARCHAR(150) NOT NULL,
    file_mime     VARCHAR(120) NOT NULL,
    file_kind     VARCHAR(10)  NOT NULL
                  CONSTRAINT ck_ahomdocumento_tipo CHECK (file_kind IN ('ppt', 'pdf', 'doc', 'xls', 'img')),
    file_size     BIGINT       NOT NULL,
    slide_count   INT,
    outline       TEXT,                     -- títulos/texto de cada diapositiva (JSON) → vista accesible
    has_preview   BOOLEAN      NOT NULL DEFAULT FALSE,
    active        BOOLEAN      NOT NULL DEFAULT TRUE,
    uploaded_by   BIGINT       CONSTRAINT fk_ahomdocumento_autor REFERENCES "AHOMcuenta"(id),
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX ix_ahomdocumento_publico ON "AHOMdocumento" (audience, active, created_at DESC);
COMMENT ON TABLE "AHOMdocumento" IS 'Presentaciones y documentos. audience=publico se muestra en la página web (/recursos)';

-- ── 4. Historiales: más tipos de adjunto ────────────────────────────────────
ALTER TABLE "AHOMconsulta" ALTER COLUMN file_mime TYPE VARCHAR(120);

-- ── 5. Vistas ────────────────────────────────────────────────────────────────
CREATE VIEW "AHOMv_notificaciones" AS
SELECT n.id, n.created_at AT TIME ZONE 'America/Lima' AS fecha, n.kind AS tipo, n.channel AS canal,
       n.destination AS destino, n.status AS estado, n.subject AS asunto,
       COALESCE(p.full_name, c.full_name) AS destinatario, n.error
FROM "AHOMnotificacion" n
LEFT JOIN "AHOMpaciente" p ON p.id = n.patient_id
LEFT JOIN "AHOMcuenta" c   ON c.id = n.account_id
ORDER BY n.created_at DESC;

CREATE VIEW "AHOMv_documentos" AS
SELECT d.id, d.title AS titulo, d.category AS categoria, d.audience AS publico, d.file_kind AS tipo,
       d.slide_count AS diapositivas, round(d.file_size / 1024.0, 1) AS kb, c.full_name AS subido_por,
       d.created_at AT TIME ZONE 'America/Lima' AS fecha
FROM "AHOMdocumento" d LEFT JOIN "AHOMcuenta" c ON c.id = d.uploaded_by
WHERE d.active ORDER BY d.created_at DESC;

-- ── 6. Política de bloqueo actualizada: al 4.º intento fallido ───────────────
COMMENT ON TABLE "AHOMcuenta" IS 'Usuarios del sistema. Bloqueo al 4.º intento fallido (failed_attempts/locked_at). Contraseñas con BCrypt.';
COMMENT ON COLUMN "AHOMportal".locked_until IS 'Al 4.º intento fallido la cuenta web del paciente se bloquea 15 minutos';
