package pe.edu.utp.tickets.notification;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;
import org.thymeleaf.ITemplateEngine;
import org.thymeleaf.context.IContext;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.ticket.CommentRepository;
import pe.edu.utp.tickets.ticket.Severity;
import pe.edu.utp.tickets.ticket.Ticket;
import pe.edu.utp.tickets.ticket.TicketComment;
import pe.edu.utp.tickets.ticket.TicketRepository;
import pe.edu.utp.tickets.ticket.TicketStatus;

@ExtendWith(MockitoExtension.class)
class NotificationPlannerTest {

    @Mock
    private TicketRepository tickets;

    @Mock
    private UserRepository users;

    @Mock
    private NotificationRepository notifications;

    @Mock
    private ITemplateEngine templates;

    @Mock
    private CommentRepository comments;

    private final Company acme = company();
    private final AppUser client = user(10L, Role.CLIENTE, acme);
    private final AppUser lead = user(20L, Role.INTERNO, null);
    private final AppUser consultant = user(21L, Role.INTERNO, null);
    private Ticket ticket;

    @BeforeEach
    void setUp() {
        ticket = new Ticket(acme, client, "VPN caída", "Sin acceso", Severity.ALTA);
        ReflectionTestUtils.setField(ticket, "id", 7L);
        lenient().when(tickets.findById(7L)).thenReturn(Optional.of(ticket));
        lenient().when(users.findByRoleAndActiveTrueOrderByName(Role.INTERNO)).thenReturn(List.of(lead, consultant));
        lenient().when(templates.process(anyString(), any(IContext.class))).thenReturn("<html></html>");
        lenient().when(notifications.save(any(Notification.class))).thenAnswer(call -> {
            Notification n = call.getArgument(0);
            ReflectionTestUtils.setField(n, "id", 100L + n.getRecipient().getId());
            return n;
        });
    }

    @Test
    void creationConfirmsToRequesterAndAlertsEveryInternalUser() {
        var messages = planner(true).messagesFor(TicketActivity.created(7L, 10L), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(10L, 20L, 21L);
        assertThat(messages.get(0).subject()).isEqualTo("[" + ticket.getCode() + "] Recibimos tu solicitud");
        assertThat(messages.get(1).subject()).contains("Nuevo ticket de Acme SAC");
    }

    @Test
    void internalAuthorOfTicketIsNotAlertedAboutItsOwnCreation() {
        var messages = planner(true).messagesFor(TicketActivity.created(7L, 20L), ticket);

        // The client is the requester here; the internal author (20) is left out.
        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(10L, 21L);
    }

    @Test
    void statusChangeNotifiesRequesterAndResponsibleButNotTheAuthor() {
        ticket.assignTo(consultant);
        ticket.update(acme, "VPN caída", "Sin acceso", Severity.ALTA, TicketStatus.EN_PROCESO);

        var messages = planner(true).messagesFor(
                TicketActivity.statusChanged(7L, 20L, TicketStatus.ABIERTO), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(10L, 21L);
        assertThat(messages.get(0).text()).isEqualTo("El estado del ticket cambió de Abierto a En proceso.");
    }

    @Test
    void selfAssignmentOnlyTellsTheRequester() {
        ticket.assignTo(lead);

        var messages = planner(true).messagesFor(TicketActivity.assigned(7L, 20L), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(10L);
        assertThat(messages.get(0).text()).isEqualTo("Usuario 20 atenderá tu solicitud.");
    }

    @Test
    void removingTheResponsibleSendsNothing() {
        assertThat(planner(true).messagesFor(TicketActivity.assigned(7L, 20L), ticket)).isEmpty();
    }

    @Test
    void clientCommentWithoutResponsibleReachesTheWholeTeam() {
        stubComment(50L, client, "La VPN sigue caída", false);

        var messages = planner(true).messagesFor(TicketActivity.commented(7L, 10L, 50L), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(20L, 21L);
        assertThat(messages.get(0).text()).isEqualTo("Usuario 10 escribió: «La VPN sigue caída»");
    }

    @Test
    void consultantCommentReachesRequesterAndNotOtherConsultants() {
        ticket.assignTo(consultant);
        stubComment(51L, consultant, "Ya lo estamos revisando", false);

        var messages = planner(true).messagesFor(TicketActivity.commented(7L, 21L, 51L), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(10L);
    }

    @Test
    void internalNoteNeverReachesTheClient() {
        ticket.assignTo(consultant);
        stubComment(52L, lead, "Cliente con contrato vencido", true);

        var messages = planner(true).messagesFor(TicketActivity.commented(7L, 20L, 52L), ticket);

        assertThat(messages).extracting(m -> m.recipient().getId()).containsExactly(21L);
        assertThat(messages.get(0).subject()).contains("Nota interna");
    }

    private void stubComment(long id, AppUser author, String body, boolean internal) {
        var comment = new TicketComment(ticket, author, body, internal);
        ReflectionTestUtils.setField(comment, "id", id);
        when(comments.findById(id)).thenReturn(Optional.of(comment));
    }

    @Test
    void enabledMailReturnsPendingNotificationsToSend() {
        var ids = planner(true).prepare(TicketActivity.created(7L, 10L));

        assertThat(ids).containsExactly(110L, 120L, 121L);
    }

    @Test
    void disabledMailStoresNotificationsAsSkippedAndSendsNothing() {
        when(notifications.save(any(Notification.class))).thenAnswer(call -> {
            Notification n = call.getArgument(0);
            assertThat(n.getStatus()).isEqualTo(NotificationStatus.OMITIDO);
            return n;
        });

        var ids = planner(false).prepare(TicketActivity.created(7L, 10L));

        assertThat(ids).isEmpty();
    }

    @Test
    void missingTicketIsIgnored() {
        when(tickets.findById(99L)).thenReturn(Optional.empty());

        assertThat(planner(true).prepare(TicketActivity.created(99L, 10L))).isEmpty();
    }

    @Test
    void templateReceivesTicketData() {
        when(templates.process(eq(NotificationPlanner.TEMPLATE), any(IContext.class))).thenAnswer(call -> {
            IContext context = call.getArgument(1);
            assertThat(context.getVariable("code")).isEqualTo(ticket.getCode());
            assertThat(context.getVariable("severity")).isEqualTo("Alta");
            assertThat(context.getVariable("assignee")).isEqualTo("Sin asignar");
            assertThat(context.getVariable("link")).isEqualTo("http://localhost:5173/#/tickets/7");
            return "<html></html>";
        });

        planner(true).prepare(TicketActivity.created(7L, 10L));
    }

    private NotificationPlanner planner(boolean enabled) {
        var settings = new MailSettings(enabled, "soporte@example.com", "", "http://localhost:5173", 3);
        return new NotificationPlanner(tickets, users, notifications, templates, settings, comments, null, null);
    }

    private static Company company() {
        var company = new Company("20100000000", "Acme SAC");
        ReflectionTestUtils.setField(company, "id", 1L);
        return company;
    }

    private static AppUser user(long id, Role role, Company company) {
        var user = new AppUser("Usuario " + id, "user" + id + "@example.com", "hash", role, company);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }
}
