package pe.respirabelleza.attendance;

import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import pe.respirabelleza.common.Body;
import pe.respirabelleza.config.Roles.Permission;
import pe.respirabelleza.security.AuthUser;

/** Asistencia: marcar ingreso/salida, historial y reporte de horas extra. */
@RestController
@RequestMapping("/api/attendance")
public class AttendanceController {

    private final AttendanceService service;

    public AttendanceController(AttendanceService service) { this.service = service; }

    @GetMapping("/status")
    @PreAuthorize("hasAuthority('attendance:self')")
    public Map<String, Object> status(@AuthenticationPrincipal AuthUser me) {
        return service.status(me.id());
    }

    @PostMapping("/check-in")
    @PreAuthorize("hasAuthority('attendance:self')")
    public ResponseEntity<Map<String, Object>> checkIn(@AuthenticationPrincipal AuthUser me,
                                                       @RequestBody(required = false) Map<String, Object> body) {
        return ResponseEntity.status(HttpStatus.CREATED).body(service.checkIn(me, Body.of(body).str("notes")));
    }

    @PostMapping("/check-out")
    @PreAuthorize("hasAuthority('attendance:self')")
    public Map<String, Object> checkOut(@AuthenticationPrincipal AuthUser me) {
        return service.checkOut(me);
    }

    /** Quien no tiene permiso de reporte solo ve sus propias marcaciones. */
    @GetMapping
    @PreAuthorize("hasAnyAuthority('attendance:self', 'attendance:report')")
    public List<Map<String, Object>> list(@AuthenticationPrincipal AuthUser me,
                                          @RequestParam(required = false) Long userId,
                                          @RequestParam(required = false) String from,
                                          @RequestParam(required = false) String to) {
        Long who = me.can(Permission.ATTENDANCE_REPORT) ? userId : Long.valueOf(me.id());
        return service.list(who, from, to);
    }

    @GetMapping("/overtime")
    @PreAuthorize("hasAuthority('attendance:report')")
    public Map<String, Object> overtime(@RequestParam(required = false) String from,
                                        @RequestParam(required = false) String to) {
        return service.overtimeReport(from, to);
    }

    @PatchMapping("/{id}")
    @PreAuthorize("hasAuthority('attendance:edit')")
    public Map<String, Object> correct(@PathVariable long id, @RequestBody Map<String, Object> body,
                                       @AuthenticationPrincipal AuthUser me) {
        return service.correct(id, Body.of(body), me);
    }
}
