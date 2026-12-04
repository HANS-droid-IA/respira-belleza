package pe.respirabelleza.security;

import java.io.IOException;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

import org.springframework.web.filter.OncePerRequestFilter;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;

import pe.respirabelleza.common.Json;

/**
 * Límite de peticiones por IP en login y recuperación (ventana deslizante):
 * 30 intentos cada 15 minutos. Complementa el bloqueo al 4.º intento por
 * cuenta frenando ataques de fuerza bruta distribuidos entre varias cuentas.
 */
public class AuthRateLimitFilter extends OncePerRequestFilter {

    private static final Set<String> PATHS = Set.of("/api/auth/login", "/api/auth/recover", "/api/auth/reset",
            "/api/portal/login", "/api/portal/register");
    private static final int LIMIT = 30;
    private static final long WINDOW_MS = 15 * 60 * 1000L;

    private final Map<String, Deque<Long>> hits = new ConcurrentHashMap<>();

    @Override
    protected boolean shouldNotFilter(HttpServletRequest req) {
        return !"POST".equals(req.getMethod()) || !PATHS.contains(req.getRequestURI());
    }

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        long now = System.currentTimeMillis();
        Deque<Long> q = hits.computeIfAbsent(req.getRemoteAddr(), k -> new ArrayDeque<>());
        boolean blocked;
        synchronized (q) {
            while (!q.isEmpty() && now - q.peekFirst() > WINDOW_MS) q.pollFirst();
            blocked = q.size() >= LIMIT;
            if (!blocked) q.addLast(now);
        }
        if (blocked) {
            Json.writeError(res, 429, "RATE_LIMIT", "Demasiadas solicitudes. Intenta en 15 minutos.");
            return;
        }
        chain.doFilter(req, res);
    }
}
