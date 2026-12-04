-- =============================================================================
--  V8 · WhatsApp Cloud API: registro de envíos y protección contra duplicados
-- =============================================================================
ALTER TABLE "AHOMnotificacion"
    ADD COLUMN provider_id VARCHAR(128),
    ADD COLUMN template    VARCHAR(80),
    ADD COLUMN attempts    SMALLINT NOT NULL DEFAULT 0;
COMMENT ON COLUMN "AHOMnotificacion".provider_id IS 'Identificador del mensaje en el proveedor (wamid de WhatsApp)';
COMMENT ON COLUMN "AHOMnotificacion".template    IS 'Plantilla de Meta usada (vacío = texto libre)';
COMMENT ON COLUMN "AHOMnotificacion".attempts    IS 'Intentos de envío realizados';

-- Antes de crear los índices únicos se conserva solo el primer aviso de cada combinación repetida.
DELETE FROM "AHOMnotificacion" n USING "AHOMnotificacion" o
WHERE n.kind = o.kind AND n.channel = o.channel AND n.id > o.id
  AND ((n.appointment_id IS NOT NULL AND n.appointment_id = o.appointment_id)
    OR (n.kind = 'bienvenida' AND n.patient_id IS NOT NULL AND n.patient_id = o.patient_id)
    OR (n.kind = 'bienvenida' AND n.account_id IS NOT NULL AND n.account_id = o.account_id));

-- Sin duplicados: una bienvenida por paciente/cuenta y canal; un aviso de cada tipo por cita y canal.
CREATE UNIQUE INDEX uq_ahomnotif_cita ON "AHOMnotificacion" (appointment_id, kind, channel) WHERE appointment_id IS NOT NULL;
CREATE UNIQUE INDEX uq_ahomnotif_bienvenida_paciente ON "AHOMnotificacion" (patient_id, channel)
    WHERE kind = 'bienvenida' AND patient_id IS NOT NULL;
CREATE UNIQUE INDEX uq_ahomnotif_bienvenida_cuenta ON "AHOMnotificacion" (account_id, channel)
    WHERE kind = 'bienvenida' AND account_id IS NOT NULL;
