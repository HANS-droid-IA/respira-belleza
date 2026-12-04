package pe.respirabelleza.bootstrap;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import pe.respirabelleza.common.ClinicClock;
import pe.respirabelleza.config.AppProperties;
import pe.respirabelleza.user.UserRepository;

/**
 * Datos de demostración del módulo comercial (fusión EstéticaPlus). Se ejecuta DESPUÉS
 * de {@link InitialDataLoader} y es idempotente: cada bloque solo actúa si falta.
 * <ol>
 *   <li>Cuentas de vendedor (contraseña = app.initial-password).</li>
 *   <li>Precio de venta y bandera "vendible" de los productos.</li>
 *   <li>~240 ventas de los últimos 60 días con su detalle y su kardex coherente.</li>
 * </ol>
 * Con {@code app.demo-data=false} no hace nada.
 */
@Component
@Order(20)
public class CommerceDemoLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(CommerceDemoLoader.class);

    /** username, correo, nombre completo */
    private static final String[][] SELLERS = {
        {"vendedor", "ventas@respirabelleza.com", "Valeria Ríos"},
        {"vend.maria", "maria.salazar@respirabelleza.com", "María Salazar"},
        {"vend.carlos", "carlos.ponce@respirabelleza.com", "Carlos Ponce"},
    };

    /** Categorías que se venden al público en el punto de venta. */
    private static final String SELLABLE_CATEGORIES = "'Dermocosmética', 'Curación', 'Medicamentos', 'Limpieza y bioseguridad'";

    private final JdbcTemplate jdbc;
    private final UserRepository users;
    private final PasswordEncoder encoder;
    private final AppProperties props;
    private final ClinicClock clock;

    public CommerceDemoLoader(JdbcTemplate jdbc, UserRepository users, PasswordEncoder encoder, AppProperties props,
                              ClinicClock clock) {
        this.jdbc = jdbc;
        this.users = users;
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (!props.demoData()) return;
        long t0 = System.currentTimeMillis();

        /* ── 1. Vendedores ── */
        Integer sellerCount = jdbc.queryForObject("""
                SELECT count(*) FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id WHERE r.code = 'vendedor'""",
                Integer.class);
        if (sellerCount != null && sellerCount == 0) {
            String hash = encoder.encode(props.initialPassword());
            for (String[] s : SELLERS) {
                Integer exists = jdbc.queryForObject("SELECT count(*) FROM \"AHOMcuenta\" WHERE username = ?", Integer.class, s[0]);
                if (exists != null && exists == 0) users.insert(s[0], s[1], s[2], "vendedor", 8, hash, false, null);
            }
        }

        /* ── 2. Precios de venta (margen 50 % – 90 % sobre el costo) ── */
        int priced = jdbc.update("""
                UPDATE "AHOMproducto"
                SET sale_price = GREATEST(ROUND(unit_cost * (1.5 + (id %% 5) * 0.1), 1), 1.00),
                    sellable   = category IN (%s)
                WHERE sale_price = 0""".formatted(SELLABLE_CATEGORIES));

        /* ── 3. Página web: especialidades del equipo médico y una cuenta de paciente de prueba ── */
        jdbc.update("""
                WITH m AS (SELECT c.id, row_number() OVER (ORDER BY c.id) AS n FROM "AHOMcuenta" c
                           JOIN "AHOMrol" r ON r.id = c.role_id WHERE r.code = 'medico' AND c.specialty IS NULL)
                UPDATE "AHOMcuenta" c SET
                    specialty = (ARRAY['Cirugía plástica facial · Rinoplastia', 'Otorrinolaringología',
                                       'Rinología y cirugía endoscópica', 'Medicina estética',
                                       'Otorrinolaringología pediátrica', 'Cirugía de cabeza y cuello',
                                       'Audiología y vértigo'])[((m.n - 1) % 7) + 1],
                    bio = 'Especialista del equipo Respira Belleza.'
                FROM m WHERE c.id = m.id""");
        Integer portal = jdbc.queryForObject("SELECT count(*) FROM \"AHOMportal\"", Integer.class);
        if (portal != null && portal == 0) {
            List<Map<String, Object>> first = jdbc.queryForList(
                    "SELECT id, email FROM \"AHOMpaciente\" WHERE email IS NOT NULL ORDER BY id LIMIT 1");
            if (!first.isEmpty()) {
                jdbc.update("INSERT INTO \"AHOMportal\" (patient_id, email, password_hash) VALUES (?, lower(?), ?)",
                        first.get(0).get("id"), first.get(0).get("email"), encoder.encode(props.initialPassword()));
                log.info("Cuenta web de paciente de prueba: {} (contraseña = app.initial-password)", first.get(0).get("email"));
            }
        }

        /* ── 4. Ventas ── */
        Integer sales = jdbc.queryForObject("SELECT count(*) FROM \"AHOMventa\"", Integer.class);
        int created = (sales != null && sales == 0) ? generateSales() : 0;

        if (priced > 0 || created > 0) {
            log.info("Datos comerciales de demostración: {} productos con precio, {} ventas ({} ms)",
                    priced, created, System.currentTimeMillis() - t0);
        }
    }

    private int generateSales() {
        List<Long> sellers = jdbc.queryForList("""
                SELECT c.id FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id
                WHERE r.code = 'vendedor' AND c.active ORDER BY c.id""", Long.class);
        List<Long> admins = jdbc.queryForList("""
                SELECT c.id FROM "AHOMcuenta" c JOIN "AHOMrol" r ON r.id = c.role_id
                WHERE r.code IN ('administrador', 'gerente') ORDER BY r.level, c.id""", Long.class);
        List<Long> patients = jdbc.queryForList("SELECT id FROM \"AHOMpaciente\" ORDER BY id", Long.class);
        List<Map<String, Object>> prods = jdbc.queryForList("""
                SELECT id, stock, sale_price FROM "AHOMproducto" WHERE active AND sellable AND sale_price > 0 ORDER BY id""");
        if (sellers.isEmpty() || admins.isEmpty() || prods.isEmpty()) return 0;

        Random rnd = new Random(2027);
        Map<Long, Double> stock = new HashMap<>();
        Map<Long, BigDecimal> price = new HashMap<>();
        for (Map<String, Object> p : prods) {
            long id = ((Number) p.get("id")).longValue();
            stock.put(id, ((Number) p.get("stock")).doubleValue());
            price.put(id, new BigDecimal(p.get("sale_price").toString()).setScale(2, RoundingMode.HALF_UP));
        }
        List<Long> productIds = new ArrayList<>(stock.keySet());
        java.util.Collections.sort(productIds);
        long verifier = admins.get(0);

        LocalDate today = clock.today();
        List<Object[]> details = new ArrayList<>();
        List<Object[]> moves = new ArrayList<>();
        int count = 0;
        for (int back = 60; back >= 0; back--) {
            LocalDate day = today.minusDays(back);
            if (day.getDayOfWeek() == java.time.DayOfWeek.SUNDAY) continue;
            int perDay = 2 + rnd.nextInt(4);
            for (int n = 0; n < perDay; n++) {
                OffsetDateTime at = day.atTime(LocalTime.of(9, 0).plusMinutes(rnd.nextInt(10 * 60 + 30)))
                        .atZone(props.zone()).toOffsetDateTime();
                if (at.isAfter(OffsetDateTime.now())) continue;

                // líneas (sin repetir producto; solo con stock suficiente)
                Map<Long, Integer> lines = new LinkedHashMap<>();
                int wanted = 1 + rnd.nextInt(3);
                for (int tries = 0; lines.size() < wanted && tries < 20; tries++) {
                    long pid = productIds.get(rnd.nextInt(productIds.size()));
                    int qty = 1 + rnd.nextInt(3);
                    if (!lines.containsKey(pid) && stock.get(pid) >= qty) lines.put(pid, qty);
                }
                if (lines.isEmpty()) continue;

                BigDecimal subtotal = BigDecimal.ZERO;
                for (var e : lines.entrySet()) {
                    subtotal = subtotal.add(price.get(e.getKey()).multiply(BigDecimal.valueOf(e.getValue())));
                }
                subtotal = subtotal.setScale(2, RoundingMode.HALF_UP);

                long seller = sellers.get(rnd.nextInt(sellers.size()));
                Long patient = !patients.isEmpty() && rnd.nextInt(100) < 65 ? patients.get(rnd.nextInt(patients.size())) : null;
                int roll = rnd.nextInt(100);
                String status = back <= 2 ? "registrada" : roll < 4 ? "anulada" : roll < 92 ? "verificada" : "registrada";
                String code = "V" + day.format(java.time.format.DateTimeFormatter.ofPattern("yyMMdd")) + "-"
                        + String.format("%06X", rnd.nextInt(0xFFFFFF));
                OffsetDateTime later = at.plusHours(2);

                Long saleId = jdbc.queryForObject("""
                        INSERT INTO "AHOMventa" (code, patient_id, seller_id, sold_at, subtotal, discount, tax, total, status,
                                                 verified_by, verified_at, voided_by, voided_at, void_reason)
                        VALUES (?, ?, ?, ?, ?, 0, 0, ?, ?, ?, ?, ?, ?, ?) RETURNING id""", Long.class,
                        code, patient, seller, at, subtotal, subtotal, status,
                        "verificada".equals(status) ? verifier : null, "verificada".equals(status) ? later : null,
                        "anulada".equals(status) ? verifier : null, "anulada".equals(status) ? later : null,
                        "anulada".equals(status) ? "Error en el registro: el cliente cambió de producto" : null);

                for (var e : lines.entrySet()) {
                    long pid = e.getKey();
                    int qty = e.getValue();
                    BigDecimal unit = price.get(pid);
                    details.add(new Object[] {saleId, pid, qty, unit, unit.multiply(BigDecimal.valueOf(qty)).setScale(2, RoundingMode.HALF_UP)});
                    double after = stock.get(pid) - qty;
                    stock.put(pid, after);
                    moves.add(new Object[] {pid, seller, "salida", qty, after, "Venta " + code, saleId, at});
                    if ("anulada".equals(status)) {
                        double back2 = after + qty;
                        stock.put(pid, back2);
                        moves.add(new Object[] {pid, verifier, "entrada", qty, back2, "Anulación " + code, saleId, later});
                    }
                }
                count++;
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMdetalle" (sale_id, product_id, quantity, unit_price, subtotal) VALUES (?, ?, ?, ?, ?)""", details);
        jdbc.batchUpdate("""
                INSERT INTO "AHOMmovimiento" (product_id, user_id, type, quantity, stock_after, reason, sale_id, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", moves);
        List<Object[]> stocks = new ArrayList<>();
        stock.forEach((id, s) -> stocks.add(new Object[] {s, id}));
        jdbc.batchUpdate("UPDATE \"AHOMproducto\" SET stock = ? WHERE id = ?", stocks);
        return count;
    }
}
