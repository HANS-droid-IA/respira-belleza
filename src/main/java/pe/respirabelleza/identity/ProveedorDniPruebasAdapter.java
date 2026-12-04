package pe.respirabelleza.identity;

import java.util.Map;
import java.util.Optional;
import java.util.Random;

/**
 * Proveedor de PRUEBAS claramente identificado: genera datos FICTICIOS.
 * No consulta RENIEC ni ningún servicio externo.
 *
 * <ul>
 *   <li>Los DNI 10000001 a 10000005 tienen nombres fijos (útiles para demostraciones).</li>
 *   <li>Cualquier otro DNI de 8 dígitos recibe un nombre inventado pero ESTABLE: el mismo DNI
 *       siempre devuelve el mismo nombre (se usa el DNI como semilla), así el autocompletado
 *       funciona con DNI escritos a mano o generados al azar.</li>
 * </ul>
 */
public class ProveedorDniPruebasAdapter implements ConsultaIdentidadPort {

    private static final Map<String, IdentidadPersona> DATOS_FIJOS = Map.of(
            "10000001", new IdentidadPersona("10000001", "ANA LUCÍA", "PRUEBA", "DEMOSTRACIÓN"),
            "10000002", new IdentidadPersona("10000002", "CARLOS ANDRÉS", "FICTICIO", "EJEMPLO"),
            "10000003", new IdentidadPersona("10000003", "MARÍA JOSÉ", "MUESTRA", "PRUEBA"),
            "10000004", new IdentidadPersona("10000004", "JORGE LUIS", "DEMO", "FICTICIO"),
            "10000005", new IdentidadPersona("10000005", "ROSA ELENA", "EJEMPLO", "MUESTRA"));

    private static final String[] NOMBRES_F = {"MARÍA", "ROSA", "LUCÍA", "CAMILA", "VALERIA", "ANDREA", "XIMENA", "DANIELA",
        "FIORELLA", "MILAGROS", "GABRIELA", "SOFÍA", "CARMEN", "PATRICIA", "KARINA", "ALEJANDRA"};
    private static final String[] NOMBRES_M = {"JOSÉ", "LUIS", "CARLOS", "JORGE", "MIGUEL", "DIEGO", "RENZO", "ANDRÉS",
        "SEBASTIÁN", "FERNANDO", "RICARDO", "MARCO", "PEDRO", "JUAN", "ALONSO", "GONZALO"};
    private static final String[] SEGUNDOS_F = {"ISABEL", "ELENA", "FERNANDA", "PAOLA", "VICTORIA", "BEATRIZ", "ALEJANDRA", "LUCÍA"};
    private static final String[] SEGUNDOS_M = {"ALEJANDRO", "ANTONIO", "MANUEL", "ENRIQUE", "RAFAEL", "ARTURO", "EDUARDO", "JAVIER"};
    private static final String[] APELLIDOS = {"QUISPE", "FLORES", "SÁNCHEZ", "RODRÍGUEZ", "GARCÍA", "MAMANI", "HUAMÁN",
        "TORRES", "RAMOS", "CHÁVEZ", "VÁSQUEZ", "CASTILLO", "MENDOZA", "ROJAS", "GUTIÉRREZ", "ESPINOZA", "PAREDES",
        "VARGAS", "SALAZAR", "CÁCERES", "PALOMINO", "CÓRDOVA", "ZEVALLOS", "VILLANUEVA", "LEÓN", "AGUILAR"};

    @Override
    public Optional<IdentidadPersona> consultarPorDni(String dni) {
        if (DATOS_FIJOS.containsKey(dni)) return Optional.of(DATOS_FIJOS.get(dni));
        if (dni == null || !dni.matches("^\\d{8}$") || dni.equals("00000000")) return Optional.empty();
        Random r = new Random(Long.parseLong(dni) * 7919L);          // semilla = DNI → siempre el mismo nombre
        boolean mujer = r.nextBoolean();
        String nombre = (mujer ? NOMBRES_F : NOMBRES_M)[r.nextInt(16)];
        String[] segundos = mujer ? SEGUNDOS_F : SEGUNDOS_M;
        if (r.nextInt(3) > 0) {
            String segundo = segundos[r.nextInt(segundos.length)];
            if (!segundo.equals(nombre)) nombre += " " + segundo;
        }
        String paterno = APELLIDOS[r.nextInt(APELLIDOS.length)];
        String materno;
        do { materno = APELLIDOS[r.nextInt(APELLIDOS.length)]; } while (materno.equals(paterno));
        return Optional.of(new IdentidadPersona(dni, nombre, paterno, materno));
    }

    @Override
    public String nombreFuente() { return "PROVEEDOR DE PRUEBAS (datos ficticios, no proviene de RENIEC)"; }

    @Override
    public boolean esProveedorPruebas() { return true; }
}
