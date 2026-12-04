package pe.respirabelleza.bootstrap;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;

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
 * Carga inicial: se ejecuta al arrancar SOLO si la base no tiene usuarios.
 *
 * <ul>
 *   <li>{@code app.demo-data=true}: genera un escenario realista de clínica de
 *       rinoplastia y otorrinolaringología para pruebas y demostraciones:
 *       20 cuentas de personal, 200 pacientes, 500 productos con su kardex,
 *       citas de los últimos y próximos 30 días, historiales de consulta y
 *       asistencia del último mes.</li>
 *   <li>{@code app.demo-data=false} (instalación real): solo crea la cuenta
 *       {@code gerente} con contraseña temporal.</li>
 * </ul>
 *
 * Los datos son pseudoaleatorios con semilla fija: cada instalación de
 * demostración genera exactamente los mismos registros (reproducible).
 * Se insertan por lotes ({@code batchUpdate}) para que tarde pocos segundos.
 */
@Component
@Order(10)   // antes que CommerceDemoLoader
public class InitialDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(InitialDataLoader.class);

    /** Personal de demostración: usuario, nombre, correo, rol. */
    private static final String[][] STAFF = {
        {"gerente", "Lucía Mendoza", "gerente@respirabelleza.com", "gerente"},
        {"admin", "Carlos Ríos", "admin@respirabelleza.com", "administrador"},
        {"admin.logistica", "Raúl Castillo", "logistica@respirabelleza.com", "administrador"},
        {"dra.vega", "Dra. Ana Vega", "ana.vega@respirabelleza.com", "medico"},
        {"dr.salas", "Dr. Jorge Salas", "jorge.salas@respirabelleza.com", "medico"},
        {"dr.paredes", "Dr. Luis Paredes", "luis.paredes@respirabelleza.com", "medico"},
        {"dra.campos", "Dra. Elena Campos", "elena.campos@respirabelleza.com", "medico"},
        {"dr.ramirez", "Dr. Martín Ramírez", "martin.ramirez@respirabelleza.com", "medico"},
        {"dra.flores", "Dra. Sofía Flores", "sofia.flores@respirabelleza.com", "medico"},
        {"dr.vargas", "Dr. Andrés Vargas", "andres.vargas@respirabelleza.com", "medico"},
        {"enf.rosa", "Rosa Quispe", "rosa.quispe@respirabelleza.com", "enfermera"},
        {"enf.lucia", "Lucía Chávez", "lucia.chavez@respirabelleza.com", "enfermera"},
        {"enf.carmen", "Carmen Rojas", "carmen.rojas@respirabelleza.com", "enfermera"},
        {"enf.patricia", "Patricia Díaz", "patricia.diaz@respirabelleza.com", "enfermera"},
        {"enf.milagros", "Milagros Torres", "milagros.torres@respirabelleza.com", "enfermera"},
        {"enf.gabriela", "Gabriela Ñique", "gabriela.nique@respirabelleza.com", "enfermera"},
        {"recepcion", "María Torres", "recepcion@respirabelleza.com", "recepcionista"},
        {"recep.ana", "Ana Gutiérrez", "ana.gutierrez@respirabelleza.com", "recepcionista"},
        {"recep.jose", "José Mendoza", "jose.mendoza@respirabelleza.com", "recepcionista"},
        {"recep.lucero", "Lucero Huamán", "lucero.huaman@respirabelleza.com", "recepcionista"},
    };

    private static final String[] FIRST = {"Valeria", "Diego", "Camila", "Mateo", "Lucía", "Sebastián", "Daniela",
        "Santiago", "Mariana", "Nicolás", "Fernanda", "Alejandro", "Gabriela", "Joaquín", "Isabella", "Rodrigo",
        "Andrea", "Gonzalo", "Paola", "Renato", "Carla", "Bruno", "Ximena", "Emilio", "Alessandra", "Franco",
        "Micaela", "Adrián", "Antonella", "Óscar", "Rocío", "Iván", "Natalia", "César", "Brenda", "Manuel"};
    private static final String[] LAST = {"Huamán", "Paredes", "Rojas", "Quispe", "Mendoza", "Flores", "García",
        "Torres", "Ramírez", "Chávez", "Vargas", "Castillo", "Salazar", "Gutiérrez", "Díaz", "Sánchez", "Cárdenas",
        "Espinoza", "Aguilar", "Medina", "Ccori", "Mamani", "Ríos", "Vega", "Campos", "Benavides", "Delgado",
        "Zevallos", "Palacios", "Montoya"};
    private static final String[] ALLERGIES = {"Penicilina", "Lidocaína", "Látex", "AINES", "Yodo", "Sulfas"};

    private static final String[] SERVICES = {"Evaluación de rinoplastia", "Control post rinoplastia",
        "Consulta otorrinolaringológica", "Endoscopia nasal", "Evaluación de septoplastia", "Audiometría",
        "Lavado de oídos", "Rinomodelación con ácido hialurónico", "Tratamiento de sinusitis",
        "Control post septoplastia", "Evaluación de ronquido y apnea", "Cauterización nasal"};
    private static final String[][] DIAGNOSES = {
        {"Desviación septal moderada", "Septoplastia programada; lavados nasales con solución salina 2 veces al día"},
        {"Giba nasal osteocartilaginosa", "Rinoplastia estructural; fotos y simulación preoperatoria"},
        {"Rinitis alérgica persistente", "Corticoide nasal 1 aplicación diaria por 30 días; antihistamínico"},
        {"Sinusitis maxilar aguda", "Antibiótico por 10 días; lavados nasales; control en 2 semanas"},
        {"Hipertrofia de cornetes", "Radiofrecuencia de cornetes; control en 1 mes"},
        {"Tapón de cerumen bilateral", "Lavado de oídos; gotas óticas por 5 días"},
        {"Hipoacusia neurosensorial leve", "Audiometría de control en 6 meses; evitar ruido intenso"},
        {"Epistaxis anterior recurrente", "Cauterización con nitrato de plata; humidificar ambiente"},
        {"Evolución post rinoplastia favorable", "Retiro de férula; masajes según indicación; control en 1 mes"},
        {"Roncopatía simple", "Polisomnografía; higiene del sueño; control de peso"},
    };

    /** Categorías de almacén: código, nombre, unidad, artículos base, variantes, costo mín–máx, vence. */
    private record Category(String code, String name, String unit, String[] items, String[] variants,
                            double minCost, double maxCost, boolean expires) { }

    private static final List<Category> CATEGORIES = List.of(
        new Category("QUI", "Quirúrgico", "unidad",
            new String[] {"Férula nasal externa", "Taponamiento nasal", "Splint septal de silicona", "Bisturí desechable",
                "Sutura nylon", "Sutura vicryl", "Osteótomo descartable", "Tijera de iris", "Pinza Adson", "Separador de Cottle"},
            new String[] {"talla S", "talla M", "talla L", "N.º 11", "N.º 15", "3-0", "4-0", "5-0", "6-0"}, 3, 180, false),
        new Category("INS", "Insumos médicos", "caja",
            new String[] {"Guantes de nitrilo", "Guantes quirúrgicos estériles", "Gasas estériles", "Mascarilla quirúrgica",
                "Jeringa descartable", "Aguja hipodérmica", "Algodón hidrófilo", "Esparadrapo hipoalergénico", "Baja lengua", "Hisopo"},
            new String[] {"talla S", "talla M", "talla L", "5 ml", "10 ml", "21G", "23G", "x100", "x50"}, 6, 60, false),
        new Category("MED", "Medicamentos", "frasco",
            new String[] {"Amoxicilina + ác. clavulánico", "Mometasona spray nasal", "Fluticasona spray", "Loratadina",
                "Paracetamol", "Ibuprofeno", "Ketorolaco", "Ciprofloxacino gotas óticas", "Oximetazolina", "Dexametasona"},
            new String[] {"250 mg", "500 mg", "875 mg", "50 mcg", "0.05%", "10 mg", "60 ml", "120 ml", "x20"}, 4, 95, true),
        new Category("ANE", "Anestesia", "ampolla",
            new String[] {"Lidocaína 2%", "Lidocaína con epinefrina", "Bupivacaína 0.5%", "Propofol", "Midazolam",
                "Tetracaína tópica", "Fentanilo", "Ondansetrón"},
            new String[] {"5 ml", "10 ml", "20 ml", "x10", "x25", "vial"}, 8, 140, true),
        new Category("INY", "Inyectables estéticos", "jeringa",
            new String[] {"Ácido hialurónico", "Ácido hialurónico con lidocaína", "Toxina botulínica", "Hidroxiapatita de calcio",
                "Bioestimulador PLLA", "Mesoterapia facial"},
            new String[] {"0.5 ml", "1 ml", "2 ml", "50 U", "100 U", "vial"}, 180, 1200, true),
        new Category("DER", "Dermocosmética", "unidad",
            new String[] {"Protector solar FPS 50", "Gel cicatrizante de silicona", "Crema reparadora", "Agua termal",
                "Limpiador facial suave", "Hidratante post procedimiento", "Árnica gel", "Serum vitamina C"},
            new String[] {"30 ml", "50 ml", "100 ml", "150 ml", "200 ml"}, 25, 160, true),
        new Category("CUR", "Curación", "unidad",
            new String[] {"Apósito nasal", "Cinta Micropore", "Steri-Strip", "Venda elástica", "Solución salina 0.9%",
                "Clorhexidina 2%", "Yodopovidona", "Gasa parafinada"},
            new String[] {"pequeño", "mediano", "grande", "1 pulgada", "2 pulgadas", "250 ml", "500 ml", "1 L"}, 2, 45, false),
        new Category("EST", "Esterilización", "paquete",
            new String[] {"Bolsa de esterilización", "Indicador biológico", "Cinta testigo autoclave", "Detergente enzimático",
                "Papel grado médico", "Campo quirúrgico"},
            new String[] {"pequeño", "mediano", "grande", "x100", "x200", "1 L", "5 L"}, 10, 220, false),
        new Category("ORL", "Equipos ORL", "unidad",
            new String[] {"Espéculo nasal", "Otoscopio", "Cánula de aspiración", "Endoscopio rígido", "Fuente de luz LED",
                "Audiómetro portátil", "Diapasón", "Rinomanómetro"},
            new String[] {"adulto", "pediátrico", "0°", "30°", "Frazier 8 Fr", "Frazier 10 Fr", "512 Hz", "256 Hz"}, 25, 4500, false),
        new Category("BIO", "Limpieza y bioseguridad", "unidad",
            new String[] {"Alcohol 70°", "Alcohol en gel", "Lejía", "Desinfectante de superficies", "Bolsa roja de residuos",
                "Contenedor punzocortantes", "Mandilón descartable", "Gorro descartable", "Botas descartables"},
            new String[] {"250 ml", "500 ml", "1 L", "galón", "x50", "x100", "3 L"}, 3, 80, false),
        new Category("OFI", "Oficina", "unidad",
            new String[] {"Papel bond A4", "Folder manila", "Archivador", "Tóner de impresora", "Lapicero azul",
                "Sobre manila", "Talonario de recetas", "Etiquetas adhesivas"},
            new String[] {"x10", "x25", "x50", "x100", "millar", "estándar"}, 2, 260, false));

    private final UserRepository users;
    private final JdbcTemplate jdbc;
    private final PasswordEncoder encoder;
    private final AppProperties props;
    private final ClinicClock clock;

    public InitialDataLoader(UserRepository users, JdbcTemplate jdbc, PasswordEncoder encoder,
                             AppProperties props, ClinicClock clock) {
        this.users = users;
        this.jdbc = jdbc;
        this.encoder = encoder;
        this.props = props;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (users.count() > 0) return;
        String hash = encoder.encode(props.initialPassword());

        if (!props.demoData()) {
            users.insert("gerente", "Gerencia", "gerente@respirabelleza.com", "gerente", 8, hash, true, null);
            log.info("Base nueva: se creó la cuenta 'gerente' con contraseña temporal (debe cambiarla al entrar).");
            return;
        }

        long t0 = System.currentTimeMillis();
        Random rnd = new Random(2026);                       // semilla fija = datos reproducibles
        LocalDate today = clock.today();
        ZoneId zone = props.zone();

        /* ── 1. Cuentas del personal ── */
        Map<String, Long> ids = new LinkedHashMap<>();
        List<Long> doctors = new ArrayList<>();
        for (String[] s : STAFF) {
            long id = users.insert(s[0], s[2], s[1], s[3], 8, hash, false, null);
            ids.put(s[0], id);
            if ("medico".equals(s[3])) doctors.add(id);
        }
        long admin = ids.get("admin");
        long recepcion = ids.get("recepcion");

        /* ── 2. Pacientes (200) ── */
        List<Object[]> patients = new ArrayList<>();
        Set<String> dnis = new HashSet<>();
        for (int i = 0; i < 200; i++) {
            String dni;
            do { dni = String.valueOf(40_000_000 + rnd.nextInt(39_999_999)); } while (!dnis.add(dni));
            String name = pick(rnd, FIRST) + " " + pick(rnd, LAST) + " " + pick(rnd, LAST);
            LocalDate birth = LocalDate.of(1960 + rnd.nextInt(47), 1 + rnd.nextInt(12), 1 + rnd.nextInt(28));
            String phone = "9" + (10_000_000 + rnd.nextInt(89_999_999));
            String email = rnd.nextInt(3) == 0 ? null
                    : strip(name.split(" ")[0] + "." + name.split(" ")[1]).toLowerCase() + i + "@correo.pe";
            String allergy = rnd.nextInt(6) == 0 ? pick(rnd, ALLERGIES) : null;
            patients.add(new Object[] {dni, name, birth, phone, email, allergy, recepcion});
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMpaciente" (dni, full_name, birth_date, phone, email, allergies, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", patients);
        List<Long> patientIds = jdbc.queryForList("SELECT id FROM \"AHOMpaciente\" ORDER BY id", Long.class);

        /* ── 3. Productos (500) y kardex ── */
        int created = 0;
        List<Object[]> products = new ArrayList<>();
        Map<String, Integer> seq = new LinkedHashMap<>();
        Set<String> names = new HashSet<>();
        outer:
        for (int round = 0; round < 50; round++) {
            for (Category c : CATEGORIES) {
                for (String item : c.items()) {
                    String variant = c.variants()[(round + Math.abs(item.hashCode())) % c.variants().length];
                    String name = item + " " + variant + (round >= c.variants().length ? " (lote " + (round / c.variants().length + 1) + ")" : "");
                    if (!names.add(name)) continue;
                    int n = seq.merge(c.code(), 1, Integer::sum);
                    String sku = c.code() + "-" + String.format("%04d", n);
                    double cost = money(c.minCost() + rnd.nextDouble() * (c.maxCost() - c.minCost()));
                    boolean costly = c.maxCost() > 1000;                 // equipos e inyectables: pocas unidades
                    double min = costly ? 1 + rnd.nextInt(3) : 2 + rnd.nextInt(19);
                    // ~12 % de productos con stock bajo para que las alertas tengan datos
                    double stock = rnd.nextInt(100) < 12 ? rnd.nextInt((int) min + 1)
                            : min + rnd.nextInt(costly ? 10 : 120);
                    LocalDate expiry = c.expires() ? today.plusDays(rnd.nextInt(100) < 8 ? 5 + rnd.nextInt(40) : 60 + rnd.nextInt(700)) : null;
                    products.add(new Object[] {sku, name, c.name(), c.unit(), bd(stock), bd(min), bd(cost), expiry});
                    if (++created == 500) break outer;
                }
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMproducto" (sku, name, category, unit, stock, min_stock, unit_cost, expiry_date)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)""", products);

        // Kardex coherente: entrada inicial hace 60 días + salidas/entradas posteriores
        List<Map<String, Object>> prodRows = jdbc.queryForList("SELECT id, stock FROM \"AHOMproducto\" ORDER BY id");
        List<Object[]> moves = new ArrayList<>();
        long[] consumers = {ids.get("enf.rosa"), ids.get("enf.lucia"), ids.get("dra.vega"), ids.get("dr.salas"), ids.get("enf.carmen")};
        for (Map<String, Object> p : prodRows) {
            long pid = ((Number) p.get("id")).longValue();
            double finalStock = ((Number) p.get("stock")).doubleValue();
            int outs = rnd.nextInt(4);
            double[] q = new double[outs];
            double consumed = 0;
            for (int i = 0; i < outs; i++) { q[i] = 1 + rnd.nextInt(6); consumed += q[i]; }
            double initial = finalStock + consumed;
            if (initial <= 0) continue;
            OffsetDateTime at = today.minusDays(60).atTime(9, 0).atZone(zone).toOffsetDateTime();
            moves.add(new Object[] {pid, admin, "entrada", bd(initial), bd(initial), "Stock inicial", at});
            double running = initial;
            for (int i = 0; i < outs; i++) {
                running -= q[i];
                at = today.minusDays(55 - i * 15L - rnd.nextInt(10)).atTime(10 + rnd.nextInt(7), rnd.nextInt(60))
                        .atZone(zone).toOffsetDateTime();
                moves.add(new Object[] {pid, consumers[rnd.nextInt(consumers.length)], "salida", bd(q[i]), bd(running),
                        "Uso en procedimiento", at});
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMmovimiento" (product_id, user_id, type, quantity, stock_after, reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", moves);

        /* ── 4. Citas (últimos y próximos 30 días) y consultas médicas ── */
        List<Object[]> appts = new ArrayList<>();
        List<Object[]> records = new ArrayList<>();
        for (int d = -30; d <= 30; d++) {
            LocalDate day = today.plusDays(d);
            if (day.getDayOfWeek() == DayOfWeek.SUNDAY) continue;
            boolean saturday = day.getDayOfWeek() == DayOfWeek.SATURDAY;
            for (long doc : doctors) {
                LocalTime t = LocalTime.of(9, 0).plusMinutes(15L * rnd.nextInt(3));
                LocalTime end = saturday ? LocalTime.of(13, 0) : LocalTime.of(18, 0);
                while (true) {
                    int dur = rnd.nextBoolean() ? 45 : 60;
                    if (t.plusMinutes(dur).isAfter(end)) break;
                    if (rnd.nextInt(100) < 70) {                               // 70 % de huecos ocupados
                        long pat = patientIds.get(rnd.nextInt(patientIds.size()));
                        String service = pick(rnd, SERVICES);
                        String status;
                        if (d < 0) {
                            int r = rnd.nextInt(100);
                            status = r < 78 ? "atendida" : r < 90 ? "no_asistio" : "cancelada";
                        } else if (d == 0) {
                            status = t.isBefore(LocalTime.now(zone)) ? "atendida" : (rnd.nextBoolean() ? "confirmada" : "programada");
                        } else {
                            status = rnd.nextInt(100) < 35 ? "confirmada" : "programada";
                        }
                        LocalDateTime start = day.atTime(t);
                        appts.add(new Object[] {pat, doc, service, start, start.plusMinutes(dur), status, recepcion});
                        if ("atendida".equals(status)) {
                            String[] dx = DIAGNOSES[rnd.nextInt(DIAGNOSES.length)];
                            records.add(new Object[] {pat, doc, service, dx[0], dx[1], null,
                                    start.plusMinutes(dur).atZone(zone).toOffsetDateTime()});
                        }
                    }
                    t = t.plusMinutes(dur + (rnd.nextInt(4) == 0 ? 15 : 0));
                }
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMcita" (patient_id, doctor_id, service, start_at, end_at, status, created_by)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", appts);
        jdbc.batchUpdate("""
                INSERT INTO "AHOMconsulta" (patient_id, author_id, title, diagnosis, treatment, notes, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)""", records);

        /* ── 5. Asistencia del último mes (con horas extra) ── */
        List<Object[]> attendance = new ArrayList<>();
        for (long uid : ids.values()) {
            for (int d = -30; d <= -1; d++) {
                LocalDate day = today.plusDays(d);
                if (day.getDayOfWeek() == DayOfWeek.SUNDAY || rnd.nextInt(100) < 8) continue;
                OffsetDateTime in = day.atTime(7, 45).plusMinutes(rnd.nextInt(35)).atZone(zone).toOffsetDateTime();
                double extra = rnd.nextInt(100) < 30 ? 0.5 + rnd.nextInt(5) * 0.5 : 0;   // 30 % de días con horas extra
                double worked = 8 + extra - (rnd.nextInt(100) < 10 ? 0.5 : 0);
                OffsetDateTime out = in.plusMinutes(Math.round(worked * 60));
                attendance.add(new Object[] {uid, day, in, out, bd(worked), bd(Math.max(0, worked - 8))});
            }
        }
        jdbc.batchUpdate("""
                INSERT INTO "AHOMasistencia" (user_id, work_date, check_in, check_out, worked_hours, overtime_hours)
                VALUES (?, ?, ?, ?, ?, ?)""", attendance);

        /* ── 6. Una solicitud de recuperación pendiente para probar el flujo del gerente ── */
        jdbc.update("INSERT INTO \"AHOMrecuperacion\" (user_id, reason) VALUES (?, ?)",
                ids.get("enf.carmen"), "Olvidé mi contraseña al volver de vacaciones");

        log.info("Datos de demostración cargados en {} ms: {} cuentas, {} pacientes, {} productos, {} movimientos, "
                + "{} citas, {} consultas, {} marcaciones.", System.currentTimeMillis() - t0, ids.size(),
                patients.size(), products.size(), moves.size(), appts.size(), records.size(), attendance.size());
    }

    /* ── utilidades ── */
    private static String pick(Random r, String[] a) { return a[r.nextInt(a.length)]; }

    private static double money(double v) { return Math.round(v * 100) / 100.0; }

    private static BigDecimal bd(double v) { return BigDecimal.valueOf(v).setScale(2, RoundingMode.HALF_UP); }

    private static String strip(String s) {
        return java.text.Normalizer.normalize(s, java.text.Normalizer.Form.NFD).replaceAll("\\p{M}", "").replace("ñ", "n");
    }
}
