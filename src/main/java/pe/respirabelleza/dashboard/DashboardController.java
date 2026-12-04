package pe.respirabelleza.dashboard;

import java.util.List;
import java.util.Map;

import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.audit.AuditListener;
import pe.respirabelleza.security.AuthUser;

/** Panel de inicio y bitácora de auditoría. */
@RestController
@RequestMapping("/api")
public class DashboardController {

    private final DashboardService dashboard;
    private final AuditListener audit;

    public DashboardController(DashboardService dashboard, AuditListener audit) {
        this.dashboard = dashboard;
        this.audit = audit;
    }

    @GetMapping("/dashboard")
    public Map<String, Object> dashboard(@AuthenticationPrincipal AuthUser me) {
        return dashboard.summary(me);
    }

    @GetMapping("/audit")
    @PreAuthorize("hasAuthority('audit:view')")
    public List<Map<String, Object>> audit() {
        return audit.latest(300);
    }
}
