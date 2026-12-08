package com.i27.helpdesk.ticket.service;

import com.i27.helpdesk.ticket.model.Ticket;
import com.i27.helpdesk.ticket.model.TicketActivity;
import com.i27.helpdesk.ticket.repository.TicketActivityRepository;
import com.i27.helpdesk.ticket.repository.TicketRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class TicketServiceTest {

    @Mock
    private TicketRepository ticketRepository;

    @Mock
    private TicketActivityRepository activityRepository;

    @Mock
    private NotificationClient notificationClient;

    @InjectMocks
    private TicketService ticketService;

    private static Ticket ticket(Long id, Long createdBy, String status, String priority) {
        Ticket t = new Ticket();
        ReflectionTestUtils.setField(t, "id", id);
        t.setCreatedBy(createdBy);
        t.setTitle("Laptop not working");
        t.setStatus(status);
        t.setPriority(priority);
        return t;
    }

    private List<TicketActivity> capturedActivities(int times) {
        ArgumentCaptor<TicketActivity> captor = ArgumentCaptor.forClass(TicketActivity.class);
        verify(activityRepository, times(times)).save(captor.capture());
        return captor.getAllValues();
    }

    // ---------- createTicket ----------

    @Test
    void createTicket_setsOpenStatusAndDefaultPriority_notifiesAndRecordsActivity() {
        Ticket input = new Ticket();
        input.setCreatedBy(7L);
        input.setTitle("Help");

        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 100L);
            return t;
        });

        Ticket saved = ticketService.createTicket(input);

        assertThat(saved.getId()).isEqualTo(100L);
        assertThat(saved.getStatus()).isEqualTo("OPEN");
        assertThat(saved.getPriority()).isEqualTo("MEDIUM");
        verify(notificationClient).sendTicketCreatedNotification(100L, 7L);

        TicketActivity activity = capturedActivities(1).get(0);
        assertThat(activity.getTicketId()).isEqualTo(100L);
        assertThat(activity.getAction()).isEqualTo("CREATED");
        assertThat(activity.getPerformedBy()).isEqualTo(7L);
        assertThat(activity.getMessage()).isEqualTo("Ticket created");
    }

    @Test
    void createTicket_keepsGivenPriority_andOverridesStatus() {
        Ticket input = new Ticket();
        input.setCreatedBy(7L);
        input.setPriority("HIGH");
        input.setStatus("CLOSED");

        when(ticketRepository.save(any(Ticket.class))).thenAnswer(inv -> inv.getArgument(0));

        Ticket saved = ticketService.createTicket(input);

        assertThat(saved.getPriority()).isEqualTo("HIGH");
        assertThat(saved.getStatus()).isEqualTo("OPEN");
    }

    // ---------- getters ----------

    @Test
    void getTicketById_returnsTicket() {
        Ticket t = ticket(1L, 7L, "OPEN", "LOW");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));

        assertThat(ticketService.getTicketById(1L)).isSameAs(t);
    }

    @Test
    void getTicketById_throwsWhenMissing() {
        when(ticketRepository.findById(99L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.getTicketById(99L))
                .isInstanceOf(RuntimeException.class)
                .hasMessage("Ticket not found");
    }

    @Test
    void listQueries_delegateToRepository() {
        List<Ticket> list = List.of(ticket(1L, 7L, "OPEN", "LOW"));
        when(ticketRepository.findByCreatedBy(7L)).thenReturn(list);
        when(ticketRepository.findByAssignedTo(3L)).thenReturn(list);
        when(ticketRepository.findByStatus("OPEN")).thenReturn(list);
        when(ticketRepository.findAll()).thenReturn(list);

        assertThat(ticketService.getTicketsByUser(7L)).isEqualTo(list);
        assertThat(ticketService.getTicketsByAgent(3L)).isEqualTo(list);
        assertThat(ticketService.getTicketsByStatus("OPEN")).isEqualTo(list);
        assertThat(ticketService.getAllTickets()).isEqualTo(list);
    }

    @Test
    void getTicketActivities_delegatesToRepository() {
        List<TicketActivity> activities = List.of(new TicketActivity());
        when(activityRepository.findByTicketIdOrderByCreatedAtAsc(1L)).thenReturn(activities);

        assertThat(ticketService.getTicketActivities(1L)).isEqualTo(activities);
    }

    // ---------- assignAgent ----------

    @Test
    void assignAgent_assignsAndSetsInProgress_notifiesAgentAndAdmin() {
        Ticket t = ticket(1L, 7L, "OPEN", "LOW");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));
        when(ticketRepository.save(t)).thenReturn(t);

        Ticket result = ticketService.assignAgent(1L, 3L, 9L);

        assertThat(result.getAssignedTo()).isEqualTo(3L);
        assertThat(result.getStatus()).isEqualTo("IN_PROGRESS");
        verify(notificationClient).sendTicketAssignedToAgent(1L, 3L);
        verify(notificationClient).sendTicketAssignedToAdmin(1L, 9L);

        TicketActivity activity = capturedActivities(1).get(0);
        assertThat(activity.getAction()).isEqualTo("ASSIGNED");
        assertThat(activity.getPerformedBy()).isEqualTo(9L);
    }

    @Test
    void assignAgent_withNullAgent_unassignsAndReopens_withoutNotifications() {
        Ticket t = ticket(1L, 7L, "IN_PROGRESS", "LOW");
        t.setAssignedTo(3L);
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));
        when(ticketRepository.save(t)).thenReturn(t);

        Ticket result = ticketService.assignAgent(1L, null, 9L);

        assertThat(result.getAssignedTo()).isNull();
        assertThat(result.getStatus()).isEqualTo("OPEN");
        verifyNoInteractions(notificationClient);

        TicketActivity activity = capturedActivities(1).get(0);
        assertThat(activity.getAction()).isEqualTo("UNASSIGNED");
        assertThat(activity.getMessage()).isEqualTo("Ticket unassigned");
    }

    @Test
    void assignAgent_throwsWhenTicketMissing() {
        when(ticketRepository.findById(1L)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.assignAgent(1L, 3L, 9L))
                .isInstanceOf(RuntimeException.class);
        verify(ticketRepository, never()).save(any());
        verifyNoInteractions(notificationClient, activityRepository);
    }

    // ---------- updateTicket ----------

    @Test
    void updateTicket_statusAndPriorityChanged_recordsBothAndNotifiesStudent() {
        Ticket t = ticket(1L, 7L, "OPEN", "LOW");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));
        when(ticketRepository.save(t)).thenReturn(t);

        Ticket result = ticketService.updateTicket(1L, "RESOLVED", "HIGH", 3L);

        assertThat(result.getStatus()).isEqualTo("RESOLVED");
        assertThat(result.getPriority()).isEqualTo("HIGH");
        verify(notificationClient).sendTicketStatusChanged(1L, 7L);

        List<TicketActivity> activities = capturedActivities(2);
        assertThat(activities).extracting(TicketActivity::getAction)
                .containsExactly("STATUS_CHANGED", "PRIORITY_CHANGED");
        assertThat(activities).extracting(TicketActivity::getMessage)
                .containsExactly("Status changed to RESOLVED", "Priority changed to HIGH");
        assertThat(activities).extracting(TicketActivity::getPerformedBy)
                .containsOnly(3L);
    }

    @Test
    void updateTicket_onlyPriorityChanged_doesNotNotify() {
        Ticket t = ticket(1L, 7L, "OPEN", "LOW");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));
        when(ticketRepository.save(t)).thenReturn(t);

        ticketService.updateTicket(1L, null, "CRITICAL", 3L);

        verifyNoInteractions(notificationClient);
        assertThat(capturedActivities(1).get(0).getAction()).isEqualTo("PRIORITY_CHANGED");
    }

    @Test
    void updateTicket_sameValues_savesButRecordsNothing() {
        Ticket t = ticket(1L, 7L, "OPEN", "LOW");
        when(ticketRepository.findById(1L)).thenReturn(Optional.of(t));
        when(ticketRepository.save(t)).thenReturn(t);

        ticketService.updateTicket(1L, "OPEN", "LOW", 3L);

        verify(ticketRepository).save(t);
        verifyNoInteractions(notificationClient, activityRepository);
    }

    @Test
    void updateTicket_throwsWhenTicketMissing() {
        when(ticketRepository.findById(anyLong())).thenReturn(Optional.empty());

        assertThatThrownBy(() -> ticketService.updateTicket(1L, "OPEN", null, 3L))
                .isInstanceOf(RuntimeException.class);
        verify(ticketRepository, never()).save(any());
    }
}
