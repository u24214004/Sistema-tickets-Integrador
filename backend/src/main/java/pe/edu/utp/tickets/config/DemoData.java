package pe.edu.utp.tickets.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.company.CompanyRepository;
import pe.edu.utp.tickets.hours.TimeEntryDtos;
import pe.edu.utp.tickets.hours.TimeEntryService;
import pe.edu.utp.tickets.ticket.Severity;
import pe.edu.utp.tickets.ticket.TicketDtos;
import pe.edu.utp.tickets.ticket.TicketService;

@Component
@ConditionalOnProperty(name = "app.demo.enabled", havingValue = "true")
public class DemoData implements CommandLineRunner {

    private final CompanyRepository companies;
    private final UserRepository users;
    private final TicketService tickets;
    private final PasswordEncoder passwords;
    private final TimeEntryService hours;
    private final String extraEmail;

    public DemoData(
            CompanyRepository companies,
            UserRepository users,
            TicketService tickets,
            PasswordEncoder passwords,
            TimeEntryService hours,
            @Value("${app.demo.extra-email:}") String extraEmail
    ) {
        this.companies = companies;
        this.users = users;
        this.tickets = tickets;
        this.passwords = passwords;
        this.hours = hours;
        this.extraEmail = extraEmail == null ? "" : extraEmail.trim();
    }

    @Override
    @Transactional
    public void run(String... args) {
        if (users.count() > 0) {
            return;
        }

        Company first = companies.save(new Company("20100000001", "Andina Industrial S.A.C."));
        Company second = companies.save(new Company("20100000002", "Comercial del Pacífico S.A.C."));

        String hash = passwords.encode("Demo2026!");

        AppUser team = users.save(new AppUser("Equipo TechConsulting", "equipo@demo.local", hash, Role.INTERNO, null));
        AppUser consultant = users.save(new AppUser("Lucía Ramos", "consultor@demo.local", hash, Role.INTERNO, null));
        AppUser client = users.save(new AppUser("Valeria Mendoza", "cliente@demo.local", hash, Role.CLIENTE, first));
        AppUser other = users.save(new AppUser("Diego Torres", "otrocliente@demo.local", hash, Role.CLIENTE, second));
        if (!extraEmail.isEmpty()) {
            // Real inbox for testing e-mail notifications; the address lives only in the local .env.
            users.save(new AppUser("Usuario de prueba", extraEmail.toLowerCase(), hash, Role.CLIENTE, first));
        }

        var invoice = tickets.create(client, new TicketDtos.CreateRequest(
                "Error al contabilizar una factura",
                "SAP muestra un error al contabilizar la factura del proveedor.",
                Severity.ALTA,
                null
        ));

        tickets.create(client, new TicketDtos.CreateRequest(
                "Consulta sobre cierre mensual",
                "Solicitamos orientación para ejecutar el cierre del módulo financiero.",
                Severity.MEDIA,
                null
        ));

        tickets.create(other, new TicketDtos.CreateRequest(
                "Acceso al módulo de inventario",
                "El usuario no puede ingresar al módulo de inventario.",
                Severity.CRITICA,
                null
        ));

        tickets.assign(team, invoice.id(), new TicketDtos.AssignRequest(consultant.getId()));

        // Today's work, so the hours tab, "Mis horas" and the home page show real numbers.
        var today = java.time.LocalDate.now(java.time.ZoneId.of("America/Lima"));
        hours.log(consultant, invoice.id(), new TimeEntryDtos.EntryRequest(today, 90,
                "Revisión del error de contabilización y del periodo contable", true, null));
        hours.log(consultant, invoice.id(), new TimeEntryDtos.EntryRequest(today, 45,
                "Reapertura del periodo y prueba con el usuario", true, null));
        hours.log(team, invoice.id(), new TimeEntryDtos.EntryRequest(today, 30,
                "Coordinación interna del caso", false, null));
    }
}
