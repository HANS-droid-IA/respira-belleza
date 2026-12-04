-- =============================================================================
--  RESPIRA BELLEZA · Base de datos "AHOMcuenta" · V1 · Esquema inicial
-- -----------------------------------------------------------------------------
--  NOMENCLATURA AHOM
--    * Base de datos:  "AHOMcuenta"
--    * Tablas:         prefijo AHOM + entidad en español y en singular
--                      ("AHOMcuenta", "AHOMproducto", "AHOMcita"...).
--    * Columnas:       snake_case; coinciden EXACTAMENTE con los campos JSON
--                      que usa la página web (full_name, start_at, stock...).
--    * Restricciones:  pk_/fk_/uq_/ck_/ix_/ex_ + tabla en minúscula.
--  Los nombres de tabla van entre comillas dobles para conservar las
--  mayúsculas (PostgreSQL convierte a minúsculas lo que no lleva comillas).
--
--  Migración versionada con Flyway: NUNCA se edita una migración ya aplicada;
--  los cambios futuros van en V3__..., V4__... para no perder datos.
-- =============================================================================

-- Necesaria para impedir cruces de citas con una restricción de exclusión.
CREATE EXTENSION IF NOT EXISTS btree_gist;

-- -----------------------------------------------------------------------------
-- AHOMrol: roles y jerarquía (nivel mayor = más autoridad)
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMrol" (
    id     SMALLSERIAL CONSTRAINT pk_ahomrol PRIMARY KEY,
    code   VARCHAR(30) NOT NULL CONSTRAINT uq_ahomrol_code UNIQUE,
    label  VARCHAR(60) NOT NULL,
    level  SMALLINT    NOT NULL CONSTRAINT ck_ahomrol_level CHECK (level BETWEEN 1 AND 10)
);
COMMENT ON TABLE "AHOMrol" IS 'Roles del sistema y su nivel jerárquico (5 = Gerente ... 1 = Recepcionista)';

INSERT INTO "AHOMrol" (code, label, level) VALUES
    ('gerente',       'Gerente',       5),
    ('administrador', 'Administrador', 4),
    ('medico',        'Médico',        3),
    ('enfermera',     'Enfermera',     2),
    ('recepcionista', 'Recepcionista', 1);

-- -----------------------------------------------------------------------------
-- AHOMcuenta: cuentas de acceso del personal (usuarios del sistema)
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMcuenta" (
    id                    BIGSERIAL    CONSTRAINT pk_ahomcuenta PRIMARY KEY,
    username              VARCHAR(30)  NOT NULL,
    email                 VARCHAR(120) NOT NULL,
    password_hash         VARCHAR(100) NOT NULL,
    full_name             VARCHAR(120) NOT NULL,
    role_id               SMALLINT     NOT NULL CONSTRAINT fk_ahomcuenta_rol REFERENCES "AHOMrol"(id),
    shift_hours           NUMERIC(4,2) NOT NULL DEFAULT 8
                          CONSTRAINT ck_ahomcuenta_jornada CHECK (shift_hours > 0 AND shift_hours <= 24),
    active                BOOLEAN      NOT NULL DEFAULT TRUE,
    failed_attempts       INTEGER      NOT NULL DEFAULT 0,
    locked_at             TIMESTAMPTZ,
    must_change_password  BOOLEAN      NOT NULL DEFAULT FALSE,
    last_login_at         TIMESTAMPTZ,
    created_by            BIGINT CONSTRAINT fk_ahomcuenta_creador REFERENCES "AHOMcuenta"(id),
    created_at            TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at            TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMcuenta" IS 'Usuarios del sistema. Bloqueo tras 5 intentos (failed_attempts/locked_at). Contraseñas con BCrypt.';
CREATE UNIQUE INDEX uq_ahomcuenta_username ON "AHOMcuenta" (lower(username));
CREATE UNIQUE INDEX uq_ahomcuenta_email    ON "AHOMcuenta" (lower(email));
CREATE INDEX ix_ahomcuenta_rol ON "AHOMcuenta" (role_id);

-- -----------------------------------------------------------------------------
-- AHOMtoken / AHOMrecuperacion: recuperación de contraseña
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMtoken" (
    id          BIGSERIAL   CONSTRAINT pk_ahomtoken PRIMARY KEY,
    user_id     BIGINT      NOT NULL CONSTRAINT fk_ahomtoken_cuenta REFERENCES "AHOMcuenta"(id) ON DELETE CASCADE,
    token_hash  CHAR(64)    NOT NULL CONSTRAINT uq_ahomtoken_hash UNIQUE,
    expires_at  TIMESTAMPTZ NOT NULL,
    used        BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMtoken" IS 'Enlaces de recuperación por correo (solo el hash SHA-256; vencen en 15 min y son de un solo uso)';

CREATE TABLE "AHOMrecuperacion" (
    id           BIGSERIAL   CONSTRAINT pk_ahomrecuperacion PRIMARY KEY,
    user_id      BIGINT      NOT NULL CONSTRAINT fk_ahomrecuperacion_cuenta REFERENCES "AHOMcuenta"(id) ON DELETE CASCADE,
    reason       VARCHAR(300),
    status       VARCHAR(12) NOT NULL DEFAULT 'pendiente'
                 CONSTRAINT ck_ahomrecuperacion_estado CHECK (status IN ('pendiente', 'aprobada', 'rechazada')),
    reviewed_by  BIGINT CONSTRAINT fk_ahomrecuperacion_revisor REFERENCES "AHOMcuenta"(id),
    reviewed_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMrecuperacion" IS 'Solicitudes de recuperación que aprueba el Gerente';
CREATE UNIQUE INDEX uq_ahomrecuperacion_pendiente ON "AHOMrecuperacion" (user_id) WHERE status = 'pendiente';

-- -----------------------------------------------------------------------------
-- AHOMasistencia: control de horario y horas extra
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMasistencia" (
    id              BIGSERIAL    CONSTRAINT pk_ahomasistencia PRIMARY KEY,
    user_id         BIGINT       NOT NULL CONSTRAINT fk_ahomasistencia_cuenta REFERENCES "AHOMcuenta"(id),
    work_date       DATE         NOT NULL,
    check_in        TIMESTAMPTZ  NOT NULL,
    check_out       TIMESTAMPTZ,
    worked_hours    NUMERIC(6,2) NOT NULL DEFAULT 0,
    overtime_hours  NUMERIC(6,2) NOT NULL DEFAULT 0,
    notes           VARCHAR(200),
    edited_by       BIGINT CONSTRAINT fk_ahomasistencia_editor REFERENCES "AHOMcuenta"(id),
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_ahomasistencia_salida CHECK (check_out IS NULL OR check_out > check_in)
);
COMMENT ON TABLE "AHOMasistencia" IS 'Marcaciones de ingreso/salida; overtime_hours = horas por encima de la jornada';
CREATE INDEX ix_ahomasistencia_cuenta_fecha ON "AHOMasistencia" (user_id, work_date);
-- Una sola jornada abierta por persona (integridad garantizada por la BD)
CREATE UNIQUE INDEX uq_ahomasistencia_abierta ON "AHOMasistencia" (user_id) WHERE check_out IS NULL;

-- -----------------------------------------------------------------------------
-- AHOMpaciente y AHOMconsulta (historial médico)
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMpaciente" (
    id          BIGSERIAL    CONSTRAINT pk_ahompaciente PRIMARY KEY,
    dni         VARCHAR(15)  NOT NULL CONSTRAINT uq_ahompaciente_dni UNIQUE,
    full_name   VARCHAR(120) NOT NULL,
    birth_date  DATE,
    phone       VARCHAR(20),
    email       VARCHAR(120),
    allergies   VARCHAR(500),
    created_by  BIGINT CONSTRAINT fk_ahompaciente_creador REFERENCES "AHOMcuenta"(id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMpaciente" IS 'Pacientes de la clínica';
CREATE INDEX ix_ahompaciente_nombre ON "AHOMpaciente" (lower(full_name));

CREATE TABLE "AHOMconsulta" (
    id          BIGSERIAL    CONSTRAINT pk_ahomconsulta PRIMARY KEY,
    patient_id  BIGINT       NOT NULL CONSTRAINT fk_ahomconsulta_paciente REFERENCES "AHOMpaciente"(id),
    author_id   BIGINT       NOT NULL CONSTRAINT fk_ahomconsulta_autor REFERENCES "AHOMcuenta"(id),
    title       VARCHAR(150) NOT NULL,
    diagnosis   TEXT,
    treatment   TEXT,
    notes       TEXT,
    file_path   VARCHAR(80),
    file_name   VARCHAR(150),
    file_mime   VARCHAR(40),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMconsulta" IS 'Historial médico: cada consulta con diagnóstico, tratamiento y adjunto opcional (PDF/JPG/PNG)';
CREATE INDEX ix_ahomconsulta_paciente ON "AHOMconsulta" (patient_id);

-- -----------------------------------------------------------------------------
-- AHOMcita: agenda. La restricción de exclusión impide que un médico tenga
-- dos citas activas que se crucen.
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMcita" (
    id          BIGSERIAL    CONSTRAINT pk_ahomcita PRIMARY KEY,
    patient_id  BIGINT       NOT NULL CONSTRAINT fk_ahomcita_paciente REFERENCES "AHOMpaciente"(id),
    doctor_id   BIGINT       NOT NULL CONSTRAINT fk_ahomcita_medico REFERENCES "AHOMcuenta"(id),
    service     VARCHAR(120) NOT NULL,
    start_at    TIMESTAMP    NOT NULL,
    end_at      TIMESTAMP    NOT NULL,
    status      VARCHAR(12)  NOT NULL DEFAULT 'programada'
                CONSTRAINT ck_ahomcita_estado CHECK (status IN ('programada', 'confirmada', 'atendida', 'cancelada', 'no_asistio')),
    notes       VARCHAR(500),
    created_by  BIGINT CONSTRAINT fk_ahomcita_creador REFERENCES "AHOMcuenta"(id),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_ahomcita_horario CHECK (end_at > start_at),
    CONSTRAINT ex_ahomcita_cruce EXCLUDE USING gist (
        doctor_id WITH =,
        tsrange(start_at, end_at) WITH &&
    ) WHERE (status NOT IN ('cancelada', 'no_asistio'))
);
COMMENT ON TABLE "AHOMcita" IS 'Agenda de citas (hora local de la clínica). No permite cruces por médico.';
CREATE INDEX ix_ahomcita_inicio ON "AHOMcita" (start_at);

-- -----------------------------------------------------------------------------
-- AHOMproducto y AHOMmovimiento: almacén con kardex
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMproducto" (
    id           BIGSERIAL     CONSTRAINT pk_ahomproducto PRIMARY KEY,
    sku          VARCHAR(40)   NOT NULL CONSTRAINT uq_ahomproducto_sku UNIQUE,
    name         VARCHAR(120)  NOT NULL,
    category     VARCHAR(60)   NOT NULL DEFAULT 'General',
    unit         VARCHAR(20)   NOT NULL DEFAULT 'unidad',
    stock        NUMERIC(12,2) NOT NULL DEFAULT 0 CONSTRAINT ck_ahomproducto_stock CHECK (stock >= 0),
    min_stock    NUMERIC(12,2) NOT NULL DEFAULT 0 CONSTRAINT ck_ahomproducto_minimo CHECK (min_stock >= 0),
    unit_cost    NUMERIC(12,2) NOT NULL DEFAULT 0 CONSTRAINT ck_ahomproducto_costo CHECK (unit_cost >= 0),
    expiry_date  DATE,
    active       BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMproducto" IS 'Productos del almacén. El stock solo cambia mediante AHOMmovimiento.';
CREATE INDEX ix_ahomproducto_categoria ON "AHOMproducto" (category);

CREATE TABLE "AHOMmovimiento" (
    id           BIGSERIAL     CONSTRAINT pk_ahommovimiento PRIMARY KEY,
    product_id   BIGINT        NOT NULL CONSTRAINT fk_ahommovimiento_producto REFERENCES "AHOMproducto"(id),
    user_id      BIGINT        NOT NULL CONSTRAINT fk_ahommovimiento_cuenta REFERENCES "AHOMcuenta"(id),
    type         VARCHAR(10)   NOT NULL CONSTRAINT ck_ahommovimiento_tipo CHECK (type IN ('entrada', 'salida', 'ajuste')),
    quantity     NUMERIC(12,2) NOT NULL CONSTRAINT ck_ahommovimiento_cantidad CHECK (quantity > 0),
    stock_after  NUMERIC(12,2) NOT NULL,
    reason       VARCHAR(200),
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMmovimiento" IS 'Kardex: entradas, salidas y ajustes de inventario';
CREATE INDEX ix_ahommovimiento_producto ON "AHOMmovimiento" (product_id);

-- -----------------------------------------------------------------------------
-- AHOMauditoria: bitácora de seguridad
-- -----------------------------------------------------------------------------
CREATE TABLE "AHOMauditoria" (
    id          BIGSERIAL   CONSTRAINT pk_ahomauditoria PRIMARY KEY,
    user_id     BIGINT CONSTRAINT fk_ahomauditoria_cuenta REFERENCES "AHOMcuenta"(id),
    action      VARCHAR(60) NOT NULL,
    entity      VARCHAR(40),
    entity_id   BIGINT,
    details     TEXT,
    ip          VARCHAR(45),
    created_at  TIMESTAMPTZ NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMauditoria" IS 'Quién hizo qué, cuándo y desde qué IP';
CREATE INDEX ix_ahomauditoria_fecha ON "AHOMauditoria" (created_at DESC);
