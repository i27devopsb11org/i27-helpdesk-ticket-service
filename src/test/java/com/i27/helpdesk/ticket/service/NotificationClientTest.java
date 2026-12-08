package com.i27.helpdesk.ticket.service;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestTemplate;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Calls the methods directly (no Spring context), so @Async does not apply
 * and each call runs synchronously.
 */
class NotificationClientTest {

    private static final String URL = "http://notification.test/notifications/event";

    private NotificationClient client;
    private MockRestServiceServer server;

    @BeforeEach
    void setUp() {
        client = new NotificationClient();
        ReflectionTestUtils.setField(client, "notificationUrl", URL);
        RestTemplate restTemplate = (RestTemplate) ReflectionTestUtils.getField(client, "restTemplate");
        server = MockRestServiceServer.bindTo(restTemplate).build();
    }

    private void expectEvent(String eventType, long ticketId, long actorId, String role, long recipientId) {
        server.expect(requestTo(URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.event_type").value(eventType))
                .andExpect(jsonPath("$.ticket_id").value(ticketId))
                .andExpect(jsonPath("$.actor_id").value(actorId))
                .andExpect(jsonPath("$.actor_role").value(role))
                .andExpect(jsonPath("$.recipient_id").value(recipientId))
                .andRespond(withSuccess());
    }

    @Test
    void sendTicketCreatedNotification_postsCreatedEvent() {
        expectEvent("TICKET_CREATED", 1, 7, "STUDENT", 7);
        client.sendTicketCreatedNotification(1L, 7L);
        server.verify();
    }

    @Test
    void sendTicketAssignedToAgent_postsAgentEvent() {
        expectEvent("TICKET_ASSIGNED_AGENT", 1, 3, "AGENT", 3);
        client.sendTicketAssignedToAgent(1L, 3L);
        server.verify();
    }

    @Test
    void sendTicketAssignedToAdmin_postsAdminEvent() {
        expectEvent("TICKET_ASSIGNED_ADMIN", 1, 9, "ADMIN", 9);
        client.sendTicketAssignedToAdmin(1L, 9L);
        server.verify();
    }

    @Test
    void sendTicketStatusChanged_postsStatusEvent() {
        expectEvent("TICKET_STATUS_CHANGED", 1, 7, "SYSTEM", 7);
        client.sendTicketStatusChanged(1L, 7L);
        server.verify();
    }

    @Test
    void send_swallowsServerErrors() {
        server.expect(requestTo(URL)).andRespond(withServerError());

        assertThatCode(() -> client.sendTicketCreatedNotification(1L, 7L))
                .doesNotThrowAnyException();
        server.verify();
    }
}
