package pe.edu.utp.tickets.ticket;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import pe.edu.utp.tickets.api.ApiException;
import pe.edu.utp.tickets.auth.AppUser;
import pe.edu.utp.tickets.auth.Role;
import pe.edu.utp.tickets.auth.UserRepository;
import pe.edu.utp.tickets.company.Company;
import pe.edu.utp.tickets.company.CompanyRepository;
import pe.edu.utp.tickets.notification.TicketActivity;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock
    private TicketRepository tickets;

    @Mock
    private CompanyRepository companies;

    @Mock
    private EventRepository events;

    @Mock
    private UserRepository users;

    @Mock
    private ApplicationEventPublisher activity;

    @Mock
    private CommentRepository comments;

    @InjectMocks
    private TicketService service;

    private final Company acme = company(1L, "Acme SAC");
    private final Company globex = company(2L, "Globex SA");
    private final AppUser client = user(10L, Role.CLIENTE, acme);
    private final AppUser agent = user(20L, Role.INTERNO, null);

    @Test
    void clientCreatesTicketForOwnCompanyAndRecordsEvent() {
        // Given
        var request = new TicketDtos.CreateRequest("  VPN   caída ", "Sin acceso", Severity.ALTA, null);
        when(companies.findById(1L)).thenReturn(Optional.of(acme));
        when(tickets.save(any(Ticket.class))).thenAnswer(call -> withId(call.getArgument(0), 100L));

        // When
        var view = service.create(client, request);

        // Then
        assertThat(view.id()).isEqualTo(100L);
        assertThat(view.companyId()).isEqualTo(1L);
        assertThat(view.title()).isEqualTo("VPN caída");
        assertThat(view.status()).isEqualTo(TicketStatus.ABIERTO);

        var event = ArgumentCaptor.forClass(TicketEvent.class);
        verify(events).save(event.capture());
        assertThat(event.getValue().getActor()).isSameAs(client);
        assertThat(event.getValue().getTicket().getId()).isEqualTo(100L);
        verify(activity).publishEvent(TicketActivity.created(100L, 10L));
    }

    @Test
    void clientCannotCreateTicketForAnotherCompany() {
        // Given
        var request = new TicketDtos.CreateRequest("Asunto", "Detalle", Severity.MEDIA, 2L);

        // When / Then
        assertThatThrownBy(() -> service.create(client, request))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(companies, tickets, events);
    }

    @Test
    void internalUserMustSelectCompany() {
        // Given
        var request = new TicketDtos.CreateRequest("Asunto", "Detalle", Severity.MEDIA, null);

        // When / Then
        assertThatThrownBy(() -> service.create(agent, request))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(companies, tickets, events);
    }

    @Test
    void unknownCompanyIsRejectedWithoutSaving() {
        // Given
        var request = new TicketDtos.CreateRequest("Asunto", "Detalle", Severity.BAJA, 99L);
        when(companies.findById(99L)).thenReturn(Optional.empty());

        // When / Then
        assertThatThrownBy(() -> service.create(agent, request))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verify(tickets, never()).save(any());
        verifyNoInteractions(events);
    }

    @Test
    void clientGetsNotFoundForAnotherCompanyTicket() {
        // Given
        when(tickets.findById(5L)).thenReturn(Optional.of(ticket(5L, globex)));

        // When / Then
        assertThatThrownBy(() -> service.detail(client, 5L))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void missingTicketReturnsNotFound() {
        // Given
        when(tickets.findById(404L)).thenReturn(Optional.empty());

        // When / Then
        assertThatThrownBy(() -> service.detail(agent, 404L))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.NOT_FOUND));
    }

    @Test
    void internalUserMovesTicketToAnotherCompanyAndChangesStatus() {
        // Given
        var existing = ticket(7L, acme);
        var request = new TicketDtos.UpdateRequest("Nuevo asunto", "Nuevo detalle",
                Severity.CRITICA, TicketStatus.EN_PROCESO, 2L);
        when(tickets.findById(7L)).thenReturn(Optional.of(existing));
        when(companies.findById(2L)).thenReturn(Optional.of(globex));

        // When
        var view = service.update(agent, 7L, request);

        // Then
        assertThat(view.companyId()).isEqualTo(2L);
        assertThat(view.status()).isEqualTo(TicketStatus.EN_PROCESO);
        assertThat(view.severity()).isEqualTo(Severity.CRITICA);
        assertThat(existing.getCompany()).isSameAs(globex);
    }

    @Test
    void clientCannotMoveOwnTicketToAnotherCompany() {
        // Given
        var existing = ticket(8L, acme);
        var request = new TicketDtos.UpdateRequest("Asunto", "Detalle",
                Severity.MEDIA, TicketStatus.RESUELTO, 2L);
        when(tickets.findById(8L)).thenReturn(Optional.of(existing));

        // When / Then
        assertThatThrownBy(() -> service.update(client, 8L, request))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(existing.getCompany()).isSameAs(acme);
        assertThat(existing.getStatus()).isEqualTo(TicketStatus.ABIERTO);
        verifyNoInteractions(companies);
    }

    @Test
    void clientCannotChangeStatusOfOwnTicket() {
        // Given
        var existing = ticket(9L, acme);
        var request = new TicketDtos.UpdateRequest("Asunto 9", "Detalle",
                Severity.MEDIA, TicketStatus.RESUELTO, null);
        when(tickets.findById(9L)).thenReturn(Optional.of(existing));

        // When / Then
        assertThatThrownBy(() -> service.update(client, 9L, request))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        assertThat(existing.getStatus()).isEqualTo(TicketStatus.ABIERTO);
        verifyNoInteractions(events);
    }

    @Test
    void clientEditsOwnTicketKeepingStatusAndEditionIsRecorded() {
        // Given
        var existing = ticket(11L, acme);
        var request = new TicketDtos.UpdateRequest("Asunto corregido", "Detalle",
                Severity.ALTA, TicketStatus.ABIERTO, null);
        when(tickets.findById(11L)).thenReturn(Optional.of(existing));

        // When
        service.update(client, 11L, request);

        // Then
        var event = ArgumentCaptor.forClass(TicketEvent.class);
        verify(events).save(event.capture());
        assertThat(event.getValue().getAction()).isEqualTo(TicketEvent.EDITED);
        assertThat(event.getValue().getDetail()).isEqualTo("asunto, severidad");
        assertThat(event.getValue().getActor()).isSameAs(client);
        verifyNoInteractions(activity);
    }

    @Test
    void internalStatusChangeIsRecordedWithPreviousAndNewStatus() {
        // Given
        var existing = ticket(12L, acme);
        var request = new TicketDtos.UpdateRequest("Asunto 12", "Detalle",
                Severity.MEDIA, TicketStatus.EN_PROCESO, 1L);
        when(tickets.findById(12L)).thenReturn(Optional.of(existing));
        when(companies.findById(1L)).thenReturn(Optional.of(acme));

        // When
        service.update(agent, 12L, request);

        // Then
        var event = ArgumentCaptor.forClass(TicketEvent.class);
        verify(events).save(event.capture());
        assertThat(event.getValue().getAction()).isEqualTo(TicketEvent.STATUS_CHANGED);
        assertThat(event.getValue().getDetail()).isEqualTo("ABIERTO -> EN_PROCESO");
        assertThat(event.getValue().getActor()).isSameAs(agent);
        verify(activity).publishEvent(TicketActivity.statusChanged(12L, 20L, TicketStatus.ABIERTO));
    }

    @Test
    void updateWithoutChangesRecordsNoEvent() {
        // Given
        var existing = ticket(13L, acme);
        var request = new TicketDtos.UpdateRequest("  Asunto   13 ", "Detalle",
                Severity.MEDIA, TicketStatus.ABIERTO, null);
        when(tickets.findById(13L)).thenReturn(Optional.of(existing));

        // When
        service.update(client, 13L, request);

        // Then
        verifyNoInteractions(events);
    }

    @Test
    void internalUserAssignsTicketAndAssignmentIsRecorded() {
        // Given
        var existing = ticket(14L, acme);
        var consultant = user(21L, Role.INTERNO, null);
        when(tickets.findById(14L)).thenReturn(Optional.of(existing));
        when(users.findById(21L)).thenReturn(Optional.of(consultant));

        // When
        var view = service.assign(agent, 14L, new TicketDtos.AssignRequest(21L));

        // Then
        assertThat(view.assigneeId()).isEqualTo(21L);
        assertThat(view.assigneeName()).isEqualTo("Usuario 21");
        var event = ArgumentCaptor.forClass(TicketEvent.class);
        verify(events).save(event.capture());
        assertThat(event.getValue().getAction()).isEqualTo(TicketEvent.ASSIGNED);
        assertThat(event.getValue().getDetail()).isEqualTo("Usuario 21");
        verify(activity).publishEvent(TicketActivity.assigned(14L, 20L));
    }

    @Test
    void reassigningToSameResponsibleRecordsNoEvent() {
        // Given
        var consultant = user(21L, Role.INTERNO, null);
        var existing = ticket(15L, acme);
        existing.assignTo(consultant);
        when(tickets.findById(15L)).thenReturn(Optional.of(existing));
        when(users.findById(21L)).thenReturn(Optional.of(consultant));

        // When
        service.assign(agent, 15L, new TicketDtos.AssignRequest(21L));

        // Then
        verifyNoInteractions(events, activity);
    }

    @Test
    void clientCannotAssignTickets() {
        // When / Then
        assertThatThrownBy(() -> service.assign(client, 1L, new TicketDtos.AssignRequest(20L)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(tickets, users, events);
    }

    @Test
    void clientUserCannotBeAssignedAsResponsible() {
        // Given
        when(tickets.findById(16L)).thenReturn(Optional.of(ticket(16L, acme)));
        when(users.findById(10L)).thenReturn(Optional.of(client));

        // When / Then
        assertThatThrownBy(() -> service.assign(agent, 16L, new TicketDtos.AssignRequest(10L)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(events);
    }

    @Test
    void clientCannotWriteInternalNotes() {
        when(tickets.findById(17L)).thenReturn(Optional.of(ticket(17L, acme)));

        assertThatThrownBy(() -> service.addComment(client, 17L, new TicketDtos.CommentRequest("Hola", true)))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.FORBIDDEN));
        verifyNoInteractions(comments, events, activity);
    }

    @Test
    void internalNoteIsSavedWithoutHistoryEvent() {
        when(tickets.findById(18L)).thenReturn(Optional.of(ticket(18L, acme)));
        when(comments.save(any(TicketComment.class))).thenAnswer(call -> {
            TicketComment c = call.getArgument(0);
            ReflectionTestUtils.setField(c, "id", 70L);
            return c;
        });

        var view = service.addComment(agent, 18L, new TicketDtos.CommentRequest("  Revisar contrato  ", true));

        assertThat(view.internal()).isTrue();
        assertThat(view.body()).isEqualTo("Revisar contrato");
        verifyNoInteractions(events);
        verify(activity).publishEvent(TicketActivity.commented(18L, 20L, 70L));
    }

    @ParameterizedTest
    @CsvSource({"-1, 10", "0, 0", "0, 51"})
    void invalidPaginationIsRejectedBeforeQuerying(int page, int size) {
        // When / Then
        assertThatThrownBy(() -> service.list(agent, page, size, null, null))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.BAD_REQUEST));
        verifyNoInteractions(tickets);
    }

    @Test
    void reportRowsRequestsOneExtraRowAndRejectsWhenLimitIsExceeded() {
        // Given
        var rows = List.of(ticket(1L, acme), ticket(2L, acme), ticket(3L, acme));
        when(tickets.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(rows));

        // When / Then
        assertThatThrownBy(() -> service.reportRows(agent, null, null, 2))
                .isInstanceOfSatisfying(ApiException.class,
                        e -> assertThat(e.getStatus()).isEqualTo(HttpStatus.PAYLOAD_TOO_LARGE));

        var pageable = ArgumentCaptor.forClass(Pageable.class);
        verify(tickets).findAll(any(Specification.class), pageable.capture());
        assertThat(pageable.getValue().getPageSize()).isEqualTo(3);
    }

    @Test
    void reportRowsReturnsAllRowsWithinLimit() {
        // Given
        var rows = List.of(ticket(1L, acme), ticket(2L, acme));
        when(tickets.findAll(any(Specification.class), any(Pageable.class))).thenReturn(new PageImpl<>(rows));

        // When
        var result = service.reportRows(client, TicketStatus.ABIERTO, Severity.ALTA, 2);

        // Then
        assertThat(result).extracting(TicketDtos.View::id).containsExactly(1L, 2L);
    }

    @Test
    void summaryCountsTotalAndEachStatus() {
        // Given: total, abiertos, en proceso, resueltos y cerrados (confirmados por el cliente)
        when(tickets.count(any(Specification.class))).thenReturn(6L, 3L, 2L, 1L, 0L);

        // When
        var summary = service.summary(client);

        // Then
        assertThat(summary).isEqualTo(new TicketDtos.Summary(6L, 3L, 2L, 1L));
    }

    private static Company company(long id, String name) {
        var company = new Company("20100000000", name);
        ReflectionTestUtils.setField(company, "id", id);
        return company;
    }

    private static AppUser user(long id, Role role, Company company) {
        var user = new AppUser("Usuario " + id, "user" + id + "@example.com", "hash", role, company);
        ReflectionTestUtils.setField(user, "id", id);
        return user;
    }

    private Ticket ticket(long id, Company company) {
        return withId(new Ticket(company, client, "Asunto " + id, "Detalle", Severity.MEDIA), id);
    }

    private static Ticket withId(Ticket ticket, long id) {
        ReflectionTestUtils.setField(ticket, "id", id);
        return ticket;
    }
}
