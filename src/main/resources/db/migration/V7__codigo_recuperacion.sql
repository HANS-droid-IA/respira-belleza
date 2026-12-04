-- =============================================================================
--  V7 · Código de recuperación por correo
--  Al 4.º intento fallido la cuenta se bloquea y se envía un código de 6 dígitos al correo
--  registrado; con ese código se crea una nueva contraseña y la cuenta se desbloquea.
--  Sirve para el personal ("AHOMcuenta") y para los pacientes de la web ("AHOMportal").
-- =============================================================================
CREATE TABLE "AHOMcodigo_recuperacion" (
    id          BIGSERIAL    CONSTRAINT pk_ahomcodigo_recuperacion PRIMARY KEY,
    tipo        VARCHAR(10)  NOT NULL CONSTRAINT ck_ahomcodigo_tipo CHECK (tipo IN ('personal', 'paciente')),
    cuenta_id   BIGINT       NOT NULL,
    code_hash   CHAR(64)     NOT NULL,
    motivo      VARCHAR(12)  NOT NULL DEFAULT 'solicitud'
                CONSTRAINT ck_ahomcodigo_motivo CHECK (motivo IN ('bloqueo', 'solicitud')),
    attempts    SMALLINT     NOT NULL DEFAULT 0,
    used        BOOLEAN      NOT NULL DEFAULT FALSE,
    expires_at  TIMESTAMPTZ  NOT NULL,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMcodigo_recuperacion" IS 'Códigos de 6 dígitos enviados por correo (solo el hash SHA-256). Vencen en 15 min, máx. 5 intentos, un solo uso';
CREATE INDEX ix_ahomcodigo_cuenta ON "AHOMcodigo_recuperacion" (tipo, cuenta_id, created_at DESC);

COMMENT ON COLUMN "AHOMportal".locked_until IS 'Al 4.º intento fallido la cuenta se bloquea 15 minutos y se envía un código de recuperación al correo';
