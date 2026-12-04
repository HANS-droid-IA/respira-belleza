-- =============================================================================
--  V6 · Ficha "Evaluación para rinoplastia" (formato FORMATO_RINO_RESPIRA_2026)
--  Cada ficha se vincula a un historial ("AHOMconsulta") para verse en la línea de tiempo
--  del paciente. Las 16 secciones del formato se guardan en "data" (JSONB); las columnas
--  propias permiten buscar y reportar sin abrir el JSON.
-- =============================================================================
CREATE TABLE "AHOMevaluacion_rino" (
    id            BIGSERIAL     CONSTRAINT pk_ahomevaluacion_rino PRIMARY KEY,
    patient_id    BIGINT        NOT NULL CONSTRAINT fk_ahomevalrino_paciente REFERENCES "AHOMpaciente"(id),
    record_id     BIGINT        NOT NULL CONSTRAINT fk_ahomevalrino_consulta REFERENCES "AHOMconsulta"(id)
                                CONSTRAINT uq_ahomevalrino_consulta UNIQUE,
    eval_date     DATE          NOT NULL DEFAULT CURRENT_DATE,
    surgery_date  DATE,
    price         NUMERIC(10,2) CONSTRAINT ck_ahomevalrino_precio CHECK (price IS NULL OR price >= 0),
    data          JSONB         NOT NULL DEFAULT '{}'::jsonb,
    created_by    BIGINT        NOT NULL CONSTRAINT fk_ahomevalrino_creador REFERENCES "AHOMcuenta"(id),
    updated_by    BIGINT        CONSTRAINT fk_ahomevalrino_editor REFERENCES "AHOMcuenta"(id),
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMevaluacion_rino" IS 'Evaluación para rinoplastia (16 secciones del formato de la clínica)';
COMMENT ON COLUMN "AHOMevaluacion_rino".data IS 'Respuestas del formato: afiliación, familiar, signos vitales, antecedentes, procedimiento, anestesia, características nasales, aspectos médicos, plan, precio y requisitos';
CREATE INDEX ix_ahomevalrino_paciente ON "AHOMevaluacion_rino" (patient_id, eval_date DESC);

CREATE VIEW "AHOMv_evaluaciones_rino" AS
SELECT e.id, e.eval_date AS fecha, p.dni, p.full_name AS paciente,
       e.data ->> 'abordaje'  AS abordaje,
       e.data ->> 'anestesia' AS anestesia,
       e.data ->> 'enfermedad' AS enfermedad,
       e.price AS precio, e.surgery_date AS fecha_cirugia,
       c.full_name AS evaluado_por, e.updated_at AS actualizado
FROM "AHOMevaluacion_rino" e
JOIN "AHOMpaciente" p ON p.id = e.patient_id
JOIN "AHOMcuenta"  c ON c.id = e.created_by;
COMMENT ON VIEW "AHOMv_evaluaciones_rino" IS 'Evaluaciones para rinoplastia con los datos principales';
