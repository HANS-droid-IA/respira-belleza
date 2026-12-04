-- =============================================================================
--  RESPIRA BELLEZA + ESTÉTICAPLUS · V3 · Módulo comercial (fusión)
-- -----------------------------------------------------------------------------
--  Incorpora a la base AHOMcuenta lo que tenía el proyecto EstéticaPlus (MySQL):
--    · rol "vendedor"
--    · "AHOMcategoria"   árbol del catálogo (patrón Composite en Java)
--    · "AHOMtratamiento" tratamientos estéticos / ORL con duración y precio
--    · "AHOMventa"       cabecera de venta (registrada → verificada | anulada)
--    · "AHOMdetalle"     líneas de la venta
--    · precio de venta y bandera "vendible" en "AHOMproducto"
--    · vínculo venta ↔ kardex en "AHOMmovimiento"
--    · vistas de reportes comerciales "AHOMv_*"
--  Nomenclatura: tablas "AHOM<nombre>" (entre comillas, respetan mayúsculas);
--  columnas en snake_case = mismas claves que usa la página web en el JSON.
-- =============================================================================

-- ── 1. Rol vendedor (mismo nivel que recepción: no gestiona a nadie) ─────────
INSERT INTO "AHOMrol" (code, label, level) VALUES ('vendedor', 'Vendedor', 1)
ON CONFLICT (code) DO NOTHING;

-- ── 2. Catálogo jerárquico ────────────────────────────────────────────────────
CREATE TABLE "AHOMcategoria" (
    id          SERIAL       CONSTRAINT pk_ahomcategoria PRIMARY KEY,
    name        VARCHAR(60)  NOT NULL CONSTRAINT uq_ahomcategoria_nombre UNIQUE,
    parent_id   INT          CONSTRAINT fk_ahomcategoria_padre REFERENCES "AHOMcategoria"(id),
    description VARCHAR(200),
    CONSTRAINT ck_ahomcategoria_padre CHECK (parent_id IS NULL OR parent_id <> id)
);
COMMENT ON TABLE "AHOMcategoria" IS 'Árbol del catálogo: familias (parent_id NULL) y categorías. AHOMproducto.category = AHOMcategoria.name';

INSERT INTO "AHOMcategoria" (name, description) VALUES
    ('Clínico',        'Insumos y equipos para procedimientos médicos y ORL'),
    ('Estética',       'Productos estéticos y dermocosméticos (vendibles al público)'),
    ('Soporte',        'Esterilización, bioseguridad y oficina');

INSERT INTO "AHOMcategoria" (name, parent_id)
SELECT c.name, f.id FROM (VALUES
    ('Quirúrgico', 'Clínico'), ('Insumos médicos', 'Clínico'), ('Medicamentos', 'Clínico'),
    ('Anestesia', 'Clínico'), ('Curación', 'Clínico'), ('Equipos ORL', 'Clínico'),
    ('Inyectables estéticos', 'Estética'), ('Dermocosmética', 'Estética'),
    ('Esterilización', 'Soporte'), ('Limpieza y bioseguridad', 'Soporte'), ('Oficina', 'Soporte')
) AS c(name, familia) JOIN "AHOMcategoria" f ON f.name = c.familia;

-- ── 3. Productos: precio de venta ───────────────────────────────────────────
ALTER TABLE "AHOMproducto"
    ADD COLUMN sale_price NUMERIC(12,2) NOT NULL DEFAULT 0
        CONSTRAINT ck_ahomproducto_precio CHECK (sale_price >= 0),
    ADD COLUMN sellable   BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN "AHOMproducto".sale_price IS 'Precio de venta al público (S/). El total de una venta SIEMPRE se calcula con este valor en el servidor';
COMMENT ON COLUMN "AHOMproducto".sellable   IS 'TRUE = aparece en el punto de venta';

-- ── 4. Tratamientos ─────────────────────────────────────────────────────────
CREATE TABLE "AHOMtratamiento" (
    id            SERIAL        CONSTRAINT pk_ahomtratamiento PRIMARY KEY,
    name          VARCHAR(120)  NOT NULL CONSTRAINT uq_ahomtratamiento_nombre UNIQUE,
    description   VARCHAR(500),
    area          VARCHAR(20)   NOT NULL DEFAULT 'estetica'
                  CONSTRAINT ck_ahomtratamiento_area CHECK (area IN ('estetica', 'cirugia', 'orl')),
    duration_min  INT           NOT NULL CONSTRAINT ck_ahomtratamiento_duracion CHECK (duration_min BETWEEN 10 AND 480),
    price         NUMERIC(10,2) NOT NULL CONSTRAINT ck_ahomtratamiento_precio CHECK (price > 0),
    requirements  VARCHAR(1000),
    active        BOOLEAN       NOT NULL DEFAULT TRUE,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE "AHOMtratamiento" IS 'Servicios que se agendan en AHOMcita (AHOMcita.service = AHOMtratamiento.name)';

INSERT INTO "AHOMtratamiento" (name, area, duration_min, price, description, requirements) VALUES
    -- Cirugía nasal (mismos nombres que usa la agenda)
    ('Evaluación de rinoplastia',            'cirugia', 45,  250.00, 'Análisis facial, fotos y simulación del resultado', 'Traer exámenes previos si los tiene'),
    ('Control post rinoplastia',             'cirugia', 30,   80.00, 'Revisión de evolución y retiro de férula', NULL),
    ('Evaluación de septoplastia',           'cirugia', 45,  220.00, 'Valoración funcional del tabique nasal', NULL),
    ('Control post septoplastia',            'cirugia', 30,   80.00, 'Control de evolución post quirúrgica', NULL),
    ('Rinomodelación con ácido hialurónico', 'cirugia', 45, 1400.00, 'Corrección nasal sin cirugía', 'Evitar antiinflamatorios 3 días antes'),
    -- Otorrinolaringología
    ('Consulta otorrinolaringológica',       'orl',     30,  140.00, 'Evaluación de nariz, garganta y oído', NULL),
    ('Endoscopia nasal',                     'orl',     30,  320.00, 'Exploración endoscópica de fosas nasales', 'No usar descongestionantes 24 h antes'),
    ('Audiometría',                          'orl',     30,  180.00, 'Evaluación de la audición', 'Evitar ruidos fuertes 12 h antes'),
    ('Lavado de oídos',                      'orl',     30,   90.00, 'Extracción de cerumen', NULL),
    ('Tratamiento de sinusitis',             'orl',     30,  160.00, 'Consulta y plan de tratamiento', NULL),
    ('Evaluación de ronquido y apnea',       'orl',     60,  260.00, 'Estudio clínico del ronquido', NULL),
    ('Cauterización nasal',                  'orl',     30,  200.00, 'Tratamiento de epistaxis recurrente', NULL),
    -- Estética (módulo EstéticaPlus)
    ('Toxina botulínica',                    'estetica', 30,  950.00, 'Tratamiento de líneas de expresión', 'No embarazo ni lactancia'),
    ('Ácido hialurónico facial',             'estetica', 45, 1200.00, 'Relleno y perfilado facial', 'Evitar antiinflamatorios 3 días antes'),
    ('Limpieza facial profunda',             'estetica', 60,  180.00, 'Higiene, extracción y mascarilla', NULL),
    ('Peeling químico',                      'estetica', 45,  350.00, 'Renovación celular controlada', 'Suspender retinoides 5 días antes'),
    ('Hidratación facial',                   'estetica', 45,  160.00, 'Hidratación intensiva con activos', NULL),
    ('Mesoterapia facial',                   'estetica', 45,  420.00, 'Microinyecciones de vitaminas y activos', NULL),
    ('Plasma rico en plaquetas',             'estetica', 60,  650.00, 'Bioestimulación con PRP autólogo', NULL),
    ('Drenaje linfático',                    'estetica', 60,  140.00, 'Masaje post operatorio', NULL);

-- ── 5. Ventas ───────────────────────────────────────────────────────────────
CREATE TABLE "AHOMventa" (
    id           BIGSERIAL     CONSTRAINT pk_ahomventa PRIMARY KEY,
    code         VARCHAR(20)   NOT NULL CONSTRAINT uq_ahomventa_codigo UNIQUE,
    patient_id   BIGINT        CONSTRAINT fk_ahomventa_paciente REFERENCES "AHOMpaciente"(id),
    seller_id    BIGINT        NOT NULL CONSTRAINT fk_ahomventa_vendedor REFERENCES "AHOMcuenta"(id),
    sold_at      TIMESTAMPTZ   NOT NULL DEFAULT now(),
    subtotal     NUMERIC(12,2) NOT NULL,
    discount     NUMERIC(12,2) NOT NULL DEFAULT 0,
    tax          NUMERIC(12,2) NOT NULL DEFAULT 0,
    total        NUMERIC(12,2) NOT NULL,
    status       VARCHAR(12)   NOT NULL DEFAULT 'registrada'
                 CONSTRAINT ck_ahomventa_estado CHECK (status IN ('registrada', 'verificada', 'anulada')),
    verified_by  BIGINT        CONSTRAINT fk_ahomventa_verifica REFERENCES "AHOMcuenta"(id),
    verified_at  TIMESTAMPTZ,
    voided_by    BIGINT        CONSTRAINT fk_ahomventa_anula REFERENCES "AHOMcuenta"(id),
    voided_at    TIMESTAMPTZ,
    void_reason  VARCHAR(255),
    CONSTRAINT ck_ahomventa_montos CHECK (subtotal > 0 AND discount >= 0 AND tax >= 0 AND total >= 0),
    CONSTRAINT ck_ahomventa_total CHECK (total = subtotal - discount + tax),
    CONSTRAINT ck_ahomventa_anulacion CHECK (status <> 'anulada' OR (voided_by IS NOT NULL AND void_reason IS NOT NULL))
);
CREATE INDEX ix_ahomventa_fecha ON "AHOMventa" (sold_at);
CREATE INDEX ix_ahomventa_vendedor ON "AHOMventa" (seller_id, sold_at);
CREATE INDEX ix_ahomventa_estado ON "AHOMventa" (status);
COMMENT ON TABLE "AHOMventa" IS 'Ventas de productos. Cada línea descuenta stock en AHOMmovimiento dentro de la misma transacción';

CREATE TABLE "AHOMdetalle" (
    id          BIGSERIAL     CONSTRAINT pk_ahomdetalle PRIMARY KEY,
    sale_id     BIGINT        NOT NULL CONSTRAINT fk_ahomdetalle_venta REFERENCES "AHOMventa"(id),
    product_id  BIGINT        NOT NULL CONSTRAINT fk_ahomdetalle_producto REFERENCES "AHOMproducto"(id),
    quantity    INT           NOT NULL CONSTRAINT ck_ahomdetalle_cantidad CHECK (quantity > 0),
    unit_price  NUMERIC(12,2) NOT NULL CONSTRAINT ck_ahomdetalle_precio CHECK (unit_price > 0),
    subtotal    NUMERIC(12,2) NOT NULL,
    CONSTRAINT uq_ahomdetalle_venta_producto UNIQUE (sale_id, product_id),
    CONSTRAINT ck_ahomdetalle_subtotal CHECK (subtotal = ROUND(unit_price * quantity, 2))
);
CREATE INDEX ix_ahomdetalle_producto ON "AHOMdetalle" (product_id);
COMMENT ON TABLE "AHOMdetalle" IS 'Líneas de AHOMventa (precio congelado al momento de la venta)';

-- Kardex ↔ venta (salida por venta / reingreso por anulación)
ALTER TABLE "AHOMmovimiento"
    ADD COLUMN sale_id BIGINT CONSTRAINT fk_ahommovimiento_venta REFERENCES "AHOMventa"(id);

-- ── 6. Vistas de reportes comerciales ────────────────────────────────────────
CREATE VIEW "AHOMv_ventas_dia" AS
SELECT (v.sold_at AT TIME ZONE 'America/Lima')::date AS dia,
       count(*)                       AS ventas,
       SUM(v.total)                   AS total,
       ROUND(AVG(v.total), 2)         AS ticket_promedio
FROM "AHOMventa" v WHERE v.status <> 'anulada'
GROUP BY 1 ORDER BY 1 DESC;

CREATE VIEW "AHOMv_ventas_vendedor" AS
SELECT c.id AS vendedor_id, c.full_name AS vendedor, c.username,
       count(v.id)                    AS ventas,
       COALESCE(SUM(v.total), 0)      AS total,
       count(v.id) FILTER (WHERE v.status = 'registrada') AS por_verificar
FROM "AHOMventa" v JOIN "AHOMcuenta" c ON c.id = v.seller_id
WHERE v.status <> 'anulada'
GROUP BY c.id, c.full_name, c.username ORDER BY total DESC;

CREATE VIEW "AHOMv_productos_mas_vendidos" AS
SELECT p.id AS producto_id, p.sku, p.name AS producto, p.category AS categoria,
       SUM(d.quantity)  AS unidades,
       SUM(d.subtotal)  AS ingresos
FROM "AHOMdetalle" d
JOIN "AHOMventa" v    ON v.id = d.sale_id AND v.status <> 'anulada'
JOIN "AHOMproducto" p ON p.id = d.product_id
GROUP BY p.id, p.sku, p.name, p.category ORDER BY unidades DESC;

CREATE VIEW "AHOMv_ventas_pendientes" AS
SELECT v.id, v.code AS codigo, v.sold_at AT TIME ZONE 'America/Lima' AS fecha,
       c.full_name AS vendedor, COALESCE(p.full_name, 'Cliente general') AS cliente, v.total
FROM "AHOMventa" v JOIN "AHOMcuenta" c ON c.id = v.seller_id
LEFT JOIN "AHOMpaciente" p ON p.id = v.patient_id
WHERE v.status = 'registrada' ORDER BY v.sold_at;

CREATE VIEW "AHOMv_catalogo" AS
SELECT f.name AS familia, cat.name AS categoria,
       count(p.id)                       AS productos,
       COALESCE(SUM(p.stock), 0)         AS stock_total,
       count(p.id) FILTER (WHERE p.sellable) AS vendibles
FROM "AHOMcategoria" cat
JOIN "AHOMcategoria" f ON f.id = cat.parent_id
LEFT JOIN "AHOMproducto" p ON p.category = cat.name AND p.active
GROUP BY f.name, cat.name ORDER BY f.name, cat.name;

CREATE VIEW "AHOMv_tratamientos" AS
SELECT t.id, t.name AS tratamiento, t.area, t.duration_min AS minutos, t.price AS precio,
       count(c.id) FILTER (WHERE c.status = 'atendida') AS atendidas,
       count(c.id) FILTER (WHERE c.start_at >= now() AT TIME ZONE 'America/Lima'
                           AND c.status IN ('programada', 'confirmada')) AS proximas
FROM "AHOMtratamiento" t
LEFT JOIN "AHOMcita" c ON c.service = t.name
GROUP BY t.id ORDER BY t.area, t.name;
