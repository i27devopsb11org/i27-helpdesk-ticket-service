package com.i27.helpdesk.ticket.controller;

import com.i27.helpdesk.ticket.model.Ticket;
import com.i27.helpdesk.ticket.model.TicketActivity;
import com.i27.helpdesk.ticket.service.TicketService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasSize;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(TicketController.class)
class TicketControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockBean
    private TicketService ticketService;

    private static Ticket ticket(Long id, Long createdBy) {
        Ticket t = new Ticket();
        ReflectionTestUtils.setField(t, "id", id);
        t.setCreatedBy(createdBy);
        t.setTitle("Laptop not working");
        t.setStatus("OPEN");
        t.setPriority("MEDIUM");
        return t;
    }

    // ---------- GET /tickets/me ----------

    @Test
    void getMyTickets_returnsTicketsForHeaderUser() throws Exception {
        when(ticketService.getTicketsByUser(7L)).thenReturn(List.of(ticket(1L, 7L)));

        mockMvc.perform(get("/tickets/me").header("X-User-Id", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].id").value(1))
                .andExpect(jsonPath("$[0].createdBy").value(7));
    }

    @Test
    void getMyTickets_withoutUserHeader_returns401() throws Exception {
        mockMvc.perform(get("/tickets/me"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    // ---------- GET /tickets/assigned-to-me ----------

    @Test
    void getMyAssignedTickets_asAgent_returnsTickets() throws Exception {
        when(ticketService.getTicketsByAgent(3L)).thenReturn(List.of(ticket(1L, 7L)));

        mockMvc.perform(get("/tickets/assigned-to-me")
                        .header("X-User-Id", "3")
                        .header("X-User-Role", "AGENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
    }

    @Test
    void getMyAssignedTickets_withoutUserHeader_returns401() throws Exception {
        mockMvc.perform(get("/tickets/assigned-to-me").header("X-User-Role", "AGENT"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    @Test
    void getMyAssignedTickets_nonAgent_returns403() throws Exception {
        mockMvc.perform(get("/tickets/assigned-to-me")
                        .header("X-User-Id", "7")
                        .header("X-User-Role", "STUDENT"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(ticketService);
    }

    // ---------- POST /tickets ----------

    @Test
    void createTicket_setsCreatedByFromHeader_returns201() throws Exception {
        when(ticketService.createTicket(any(Ticket.class))).thenAnswer(inv -> {
            Ticket t = inv.getArgument(0);
            ReflectionTestUtils.setField(t, "id", 10L);
            t.setStatus("OPEN");
            return t;
        });

        mockMvc.perform(post("/tickets")
                        .header("X-User-Id", "7")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Help\",\"description\":\"VPN down\",\"createdBy\":999}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.id").value(10))
                .andExpect(jsonPath("$.createdBy").value(7))
                .andExpect(jsonPath("$.status").value("OPEN"));

        ArgumentCaptor<Ticket> captor = ArgumentCaptor.forClass(Ticket.class);
        verify(ticketService).createTicket(captor.capture());
        assertThat(captor.getValue().getCreatedBy()).isEqualTo(7L);
        assertThat(captor.getValue().getTitle()).isEqualTo("Help");
    }

    @Test
    void createTicket_withoutUserHeader_returns401() throws Exception {
        mockMvc.perform(post("/tickets")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Help\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    // ---------- GET /tickets (filters) ----------

    @Test
    void getTickets_noFilters_returnsAll() throws Exception {
        when(ticketService.getAllTickets()).thenReturn(List.of(ticket(1L, 7L), ticket(2L, 8L)));

        mockMvc.perform(get("/tickets"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(2)));
    }

    @Test
    void getTickets_byCreatedBy() throws Exception {
        when(ticketService.getTicketsByUser(7L)).thenReturn(List.of(ticket(1L, 7L)));

        mockMvc.perform(get("/tickets").param("createdBy", "7"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        verify(ticketService).getTicketsByUser(7L);
    }

    @Test
    void getTickets_byAssignedTo() throws Exception {
        when(ticketService.getTicketsByAgent(3L)).thenReturn(List.of());

        mockMvc.perform(get("/tickets").param("assignedTo", "3"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(0)));
        verify(ticketService).getTicketsByAgent(3L);
    }

    @Test
    void getTickets_byStatus() throws Exception {
        when(ticketService.getTicketsByStatus("OPEN")).thenReturn(List.of(ticket(1L, 7L)));

        mockMvc.perform(get("/tickets").param("status", "OPEN"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        verify(ticketService).getTicketsByStatus("OPEN");
    }

    @Test
    void getTickets_createdByTakesPrecedenceOverOtherFilters() throws Exception {
        when(ticketService.getTicketsByUser(7L)).thenReturn(List.of());

        mockMvc.perform(get("/tickets")
                        .param("createdBy", "7")
                        .param("assignedTo", "3")
                        .param("status", "OPEN"))
                .andExpect(status().isOk());

        verify(ticketService).getTicketsByUser(7L);
        verify(ticketService, never()).getTicketsByAgent(any());
        verify(ticketService, never()).getTicketsByStatus(any());
    }

    // ---------- PUT /tickets/{id}/assign ----------

    @Test
    void assignTicket_passesAgentAndAdminIds() throws Exception {
        Ticket assigned = ticket(1L, 7L);
        assigned.setAssignedTo(3L);
        assigned.setStatus("IN_PROGRESS");
        when(ticketService.assignAgent(1L, 3L, 9L)).thenReturn(assigned);

        mockMvc.perform(put("/tickets/1/assign")
                        .header("X-User-Id", "9")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentId\":3}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assignedTo").value(3))
                .andExpect(jsonPath("$.status").value("IN_PROGRESS"));
    }

    @Test
    void assignTicket_withNullAgent_unassigns() throws Exception {
        when(ticketService.assignAgent(eq(1L), isNull(), eq(9L))).thenReturn(ticket(1L, 7L));

        mockMvc.perform(put("/tickets/1/assign")
                        .header("X-User-Id", "9")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentId\":null}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("OPEN"));

        verify(ticketService).assignAgent(1L, null, 9L);
    }

    @Test
    void assignTicket_withoutUserHeader_returns401() throws Exception {
        mockMvc.perform(put("/tickets/1/assign")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"agentId\":3}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    // ---------- PUT /tickets/{id} ----------

    @Test
    void updateTicket_passesStatusPriorityAndUser() throws Exception {
        Ticket updated = ticket(1L, 7L);
        updated.setStatus("RESOLVED");
        updated.setPriority("HIGH");
        when(ticketService.updateTicket(1L, "RESOLVED", "HIGH", 3L)).thenReturn(updated);

        mockMvc.perform(put("/tickets/1")
                        .header("X-User-Id", "3")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\",\"priority\":\"HIGH\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("RESOLVED"))
                .andExpect(jsonPath("$.priority").value("HIGH"));
    }

    @Test
    void updateTicket_withoutUserHeader_returns401() throws Exception {
        mockMvc.perform(put("/tickets/1")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"status\":\"RESOLVED\"}"))
                .andExpect(status().isUnauthorized());
        verifyNoInteractions(ticketService);
    }

    // ---------- GET /tickets/{id} and activities ----------

    @Test
    void getTicketById_returnsTicket() throws Exception {
        when(ticketService.getTicketById(1L)).thenReturn(ticket(1L, 7L));

        mockMvc.perform(get("/tickets/1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(1))
                .andExpect(jsonPath("$.title").value("Laptop not working"));
    }

    @Test
    void getTicketActivities_returnsTimeline() throws Exception {
        TicketActivity a = new TicketActivity();
        a.setTicketId(1L);
        a.setAction("CREATED");
        a.setPerformedBy(7L);
        a.setMessage("Ticket created");
        when(ticketService.getTicketActivities(1L)).thenReturn(List.of(a));

        mockMvc.perform(get("/tickets/1/activities"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].action").value("CREATED"))
                .andExpect(jsonPath("$[0].ticketId").value(1));
    }
}
