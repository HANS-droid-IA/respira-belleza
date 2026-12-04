package pe.respirabelleza.docs;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import org.springframework.stereotype.Component;

/**
 * Lee una presentación PowerPoint (.pptx) SIN programas externos, para hacerla visible y accesible:
 * <ul>
 *   <li><b>Miniatura</b>: PowerPoint guarda una imagen de la portada en {@code docProps/thumbnail.jpeg}.</li>
 *   <li><b>Contenido</b>: título y texto de cada diapositiva ({@code ppt/slides/slideN.xml}), que se
 *       muestran como diapositivas de texto navegables (útil también para lectores de pantalla).</li>
 * </ul>
 * Protección ante archivos maliciosos: máximo 300 diapositivas y 2 MB leídos por diapositiva.
 */
@Component
public class PresentacionInspector {

    /** Una diapositiva: número, título y líneas de texto. */
    public record Diapositiva(int n, String title, List<String> lines) { }

    /** Resultado de inspeccionar la presentación. */
    public record Inspeccion(int slideCount, List<Diapositiva> slides, boolean hasThumbnail) { }

    private static final Pattern SLIDE = Pattern.compile("^ppt/slides/slide(\\d+)\\.xml$");
    private static final Pattern PARRAFO = Pattern.compile("<a:p[ >].*?</a:p>", Pattern.DOTALL);
    private static final Pattern TEXTO = Pattern.compile("<a:t>(.*?)</a:t>", Pattern.DOTALL);
    private static final Pattern NUMERACION = Pattern.compile("^\\d{1,3}(\\s*/\\s*\\d{1,3})?$");
    private static final int MAX_SLIDES = 300;
    private static final int MAX_XML = 2 * 1024 * 1024;
    private static final int MAX_THUMB = 3 * 1024 * 1024;

    public Inspeccion inspeccionar(Path pptx) {
        try (ZipFile zip = new ZipFile(pptx.toFile())) {
            TreeMap<Integer, ZipEntry> slides = new TreeMap<>();
            boolean thumb = false;
            Enumeration<? extends ZipEntry> en = zip.entries();
            while (en.hasMoreElements()) {
                ZipEntry e = en.nextElement();
                Matcher m = SLIDE.matcher(e.getName());
                if (m.matches() && slides.size() < MAX_SLIDES) slides.put(Integer.parseInt(m.group(1)), e);
                if ("docProps/thumbnail.jpeg".equals(e.getName())) thumb = true;
            }
            List<Diapositiva> out = new ArrayList<>();
            int n = 0;
            for (ZipEntry e : slides.values()) {
                n++;
                List<String> paras = new ArrayList<>(parrafos(leer(zip, e, MAX_XML)));
                paras.removeIf(p -> NUMERACION.matcher(p).matches());          // "2 / 6", "3"
                paras.replaceAll(p -> p.replaceFirst("^[•·▪●◦\\-–]\\s*", ""));    // viñetas escritas a mano
                int t = 0;
                // "ANTETÍTULO" corto en mayúsculas seguido del título real (típico en portadas)
                if (paras.size() > 1 && paras.get(0).length() <= 40 && paras.get(0).equals(paras.get(0).toUpperCase())
                        && !paras.get(1).equals(paras.get(1).toUpperCase())) t = 1;
                String title = paras.isEmpty() ? "Diapositiva " + n : paras.get(t);
                List<String> lines = new ArrayList<>();
                for (int i = 0; i < paras.size() && lines.size() < 12; i++) if (i != t) lines.add(paras.get(i));
                out.add(new Diapositiva(n, recortar(title, 160), lines.stream().map(l -> recortar(l, 300)).toList()));
            }
            return new Inspeccion(slides.size(), out, thumb);
        } catch (IOException | RuntimeException e) {
            return new Inspeccion(0, List.of(), false);                  // archivo raro: se muestra solo el ícono
        }
    }

    /** Imagen de portada guardada por PowerPoint (o null). */
    public byte[] miniatura(Path pptx) {
        try (ZipFile zip = new ZipFile(pptx.toFile())) {
            ZipEntry e = zip.getEntry("docProps/thumbnail.jpeg");
            if (e == null) return null;
            byte[] data = leer(zip, e, MAX_THUMB);
            return data.length >= 4 && (data[0] & 0xFF) == 0xFF && (data[1] & 0xFF) == 0xD8 ? data : null;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    private static byte[] leer(ZipFile zip, ZipEntry e, int max) throws IOException {
        try (InputStream in = zip.getInputStream(e)) {
            return in.readNBytes(max);
        }
    }

    private static List<String> parrafos(byte[] xml) {
        String s = new String(xml, StandardCharsets.UTF_8);
        List<String> out = new ArrayList<>();
        Matcher p = PARRAFO.matcher(s);
        while (p.find()) {
            StringBuilder sb = new StringBuilder();
            Matcher t = TEXTO.matcher(p.group());
            while (t.find()) sb.append(t.group(1));
            String text = unescape(sb.toString()).strip();
            if (!text.isEmpty()) out.add(text);
        }
        return out;
    }

    private static String unescape(String s) {
        String r = s.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&apos;", "'");
        Matcher m = Pattern.compile("&#(x?)([0-9A-Fa-f]+);").matcher(r);
        StringBuilder sb = new StringBuilder();
        while (m.find()) {
            int cp = Integer.parseInt(m.group(2), m.group(1).isEmpty() ? 10 : 16);
            m.appendReplacement(sb, Matcher.quoteReplacement(Character.isValidCodePoint(cp) ? new String(Character.toChars(cp)) : ""));
        }
        m.appendTail(sb);
        return sb.toString().replace("&amp;", "&");
    }

    private static String recortar(String s, int max) { return s.length() > max ? s.substring(0, max) + "…" : s; }
}
