package pe.respirabelleza.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Rutas amigables de la página web pública y de la intranet.
 * <pre>
 *   /              → index.html          (inicio de la página web)
 *   /tratamientos  → tratamientos.html
 *   /productos     → productos.html
 *   /recursos      → recursos.html       (guías y presentaciones para pacientes)
 *   /mi-cuenta     → mi-cuenta.html      (registro, reservas y "Mis citas" del paciente)
 *   /intranet      → intranet/index.html (sistema del personal)
 * </pre>
 */
@Configuration
public class WebPagesConfig implements WebMvcConfigurer {

    @Override
    public void addViewControllers(ViewControllerRegistry r) {
        r.addViewController("/tratamientos").setViewName("forward:/tratamientos.html");
        r.addViewController("/productos").setViewName("forward:/productos.html");
        r.addViewController("/mi-cuenta").setViewName("forward:/mi-cuenta.html");
        r.addViewController("/recursos").setViewName("forward:/recursos.html");
        r.addRedirectViewController("/intranet", "/intranet/");
        r.addViewController("/intranet/").setViewName("forward:/intranet/index.html");
    }
}
