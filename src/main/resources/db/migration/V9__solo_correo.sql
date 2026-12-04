-- =============================================================================
--  V9 · Avisos solo por correo: se retira el canal WhatsApp
--  (V8 se conserva tal cual porque ya está aplicada; aquí se deshace lo que era de WhatsApp)
-- =============================================================================
DELETE FROM "AHOMnotificacion" WHERE channel = 'whatsapp';

ALTER TABLE "AHOMnotificacion" DROP CONSTRAINT ck_ahomnotificacion_canal;
ALTER TABLE "AHOMnotificacion" ADD CONSTRAINT ck_ahomnotificacion_canal CHECK (channel IN ('email', 'interno'));

ALTER TABLE "AHOMnotificacion" DROP COLUMN IF EXISTS template, DROP COLUMN IF EXISTS provider_id;

COMMENT ON TABLE "AHOMnotificacion" IS 'Avisos automáticos por correo (bienvenida, confirmación y cancelación de citas); "interno" = sin correo, solo registro';
