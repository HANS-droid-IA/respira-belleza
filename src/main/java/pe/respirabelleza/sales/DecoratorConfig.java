package pe.respirabelleza.sales;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import pe.respirabelleza.audit.DomainEvents;
import pe.respirabelleza.notification.CanalNotificacionFactory;
import pe.respirabelleza.sales.decorator.AuditoriaVentaDecorator;
import pe.respirabelleza.sales.decorator.NotificacionVentaDecorator;

/**
 * Ensambla la cadena de decoradores del registro de ventas:
 * <pre>  Notificación( Auditoría( Base → VentaFacade ) )</pre>
 * El controlador solo conoce la interfaz {@link RegistroVentaService}.
 */
@Configuration
public class DecoratorConfig {

    @Bean
    public RegistroVentaService registroVentaService(VentaFacade facade, SalesRepository repo,
                                                     DomainEvents events, CanalNotificacionFactory canal) {
        RegistroVentaService base = new RegistroVentaServiceBase(facade, repo);
        RegistroVentaService conAuditoria = new AuditoriaVentaDecorator(base, events);
        return new NotificacionVentaDecorator(conAuditoria, canal);
    }
}
