package pe.respirabelleza.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.UsernamePasswordAuthenticationFilter;
import org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter;

import pe.respirabelleza.common.Json;
import pe.respirabelleza.security.AuthRateLimitFilter;
import pe.respirabelleza.security.JwtAuthenticationFilter;
import pe.respirabelleza.security.JwtService;
import pe.respirabelleza.user.UserRepository;

/**
 * Configuración de Spring Security.
 *
 * <ul>
 *   <li>API sin estado: sesión por token Bearer (JWT), sin cookies → CSRF no aplica.</li>
 *   <li>Cadena de filtros: límite por IP → autenticación JWT → autorización.</li>
 *   <li>Autorización fina por permiso con {@code @PreAuthorize} en cada endpoint.</li>
 *   <li>Cabeceras de seguridad: CSP estricta (sin scripts inline ni de terceros),
 *       anti-clickjacking, nosniff y política de referencia.</li>
 * </ul>
 */
@Configuration
@EnableMethodSecurity
public class SecurityConfig {

    private static final String CSP = String.join("; ",
            "default-src 'self'",
            "script-src 'self'",
            "style-src 'self'",
            "font-src 'self'",
            "img-src 'self' data: blob:",              // blob: miniaturas protegidas de presentaciones
            "object-src 'none'",
            "frame-ancestors 'none'",
            "base-uri 'self'",
            "form-action 'self'");

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http, JwtService jwt, UserRepository users) throws Exception {
        http
            .csrf(csrf -> csrf.disable())
            .httpBasic(b -> b.disable())
            .formLogin(f -> f.disable())
            .logout(l -> l.disable())
            .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
            .headers(h -> h
                .contentSecurityPolicy(c -> c.policyDirectives(CSP))
                .frameOptions(f -> f.deny())
                .referrerPolicy(r -> r.policy(ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN)))
            .authorizeHttpRequests(a -> a
                .requestMatchers(HttpMethod.POST, "/api/auth/login", "/api/auth/recover", "/api/auth/reset", "/api/auth/reset-code").permitAll()
                .requestMatchers(HttpMethod.POST, "/api/portal/login", "/api/portal/register", "/api/portal/recover", "/api/portal/reset-code").permitAll()
                .requestMatchers(HttpMethod.GET, "/api/public/**").permitAll()          // página web pública
                .requestMatchers(HttpMethod.GET, "/api/files/**").permitAll()           // enlace firmado (2 min)
                .requestMatchers("/api/**").authenticated()
                .anyRequest().permitAll())                       // frontend estático
            .exceptionHandling(e -> e
                .authenticationEntryPoint((req, res, ex) ->
                        Json.writeError(res, 401, "UNAUTHORIZED", "No autenticado"))
                .accessDeniedHandler((req, res, ex) ->
                        Json.writeError(res, 403, "FORBIDDEN", "No tiene permisos para esta acción")))
            // Los filtros se crean aquí (no como @Component) para que no se registren dos veces.
            .addFilterBefore(new AuthRateLimitFilter(), UsernamePasswordAuthenticationFilter.class)
            .addFilterBefore(new JwtAuthenticationFilter(jwt, users), UsernamePasswordAuthenticationFilter.class);
        return http.build();
    }

    /** BCrypt con factor 12 (≈250 ms por verificación: lento a propósito contra fuerza bruta). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder(12);
    }
}
