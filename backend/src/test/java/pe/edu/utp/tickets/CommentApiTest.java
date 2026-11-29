package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class CommentApiTest {

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    void conversationShowsInternalNotesOnlyToTheTeam() throws Exception {
        String client = login("cliente@demo.local");
        String team = login("equipo@demo.local");
        long ticketId = createTicket(client);

        comment(client, ticketId, "{\"body\":\"  No puedo ingresar  \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.body").value("No puedo ingresar"))
                .andExpect(jsonPath("$.authorRole").value("CLIENTE"))
                .andExpect(jsonPath("$.internal").value(false));
        comment(team, ticketId, "{\"body\":\"Revisar permisos en SAP\",\"internal\":true}")
                .andExpect(status().isCreated());
        comment(team, ticketId, "{\"body\":\"Ya restablecimos tu acceso\"}")
                .andExpect(status().isCreated());

        JsonNode teamView = read(get("/api/tickets/" + ticketId + "/comments"), team);
        assertThat(teamView.findValuesAsText("body"))
                .containsExactly("No puedo ingresar", "Revisar permisos en SAP", "Ya restablecimos tu acceso");

        JsonNode clientView = read(get("/api/tickets/" + ticketId + "/comments"), client);
        assertThat(clientView.findValuesAsText("body"))
                .containsExactly("No puedo ingresar", "Ya restablecimos tu acceso");

        // Only public comments reach the history, so the client cannot infer that a note exists.
        JsonNode history = read(get("/api/tickets/" + ticketId + "/events"), client);
        assertThat(history.findValuesAsText("action")).containsExactly("CREACION", "COMENTARIO", "COMENTARIO");
    }

    @Test
    void clientCannotWriteInternalNotes() throws Exception {
        String client = login("cliente@demo.local");
        comment(client, createTicket(client), "{\"body\":\"Secreto\",\"internal\":true}")
                .andExpect(status().isForbidden());
    }

    @Test
    void otherCompanyCannotReadOrWriteTheConversation() throws Exception {
        long ticketId = createTicket(login("cliente@demo.local"));
        String other = login("otrocliente@demo.local");

        mvc.perform(get("/api/tickets/" + ticketId + "/comments").header("Authorization", "Bearer " + other))
                .andExpect(status().isNotFound());
        comment(other, ticketId, "{\"body\":\"Hola\"}").andExpect(status().isNotFound());
    }

    @Test
    void blankCommentIsRejected() throws Exception {
        String client = login("cliente@demo.local");
        comment(client, createTicket(client), "{\"body\":\"   \"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.body").value("Escribe un comentario"));
    }

    private org.springframework.test.web.servlet.ResultActions comment(String token, long ticketId, String body)
            throws Exception {
        return mvc.perform(post("/api/tickets/" + ticketId + "/comments")
                .header("Authorization", "Bearer " + token)
                .contentType(MediaType.APPLICATION_JSON)
                .content(body));
    }

    private JsonNode read(org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder request,
                          String token) throws Exception {
        var result = mvc.perform(request.header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString());
    }

    private long createTicket(String token) throws Exception {
        var result = mvc.perform(post("/api/tickets")
                        .header("Authorization", "Bearer " + token)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"title\":\"Conversación\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}"))
                .andExpect(status().isCreated())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("id").asLong();
    }

    private String login(String email) throws Exception {
        String body = json.writeValueAsString(Map.of("email", email, "password", "Demo2026!"));
        var result = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        return json.readTree(result.getResponse().getContentAsString()).get("token").asText();
    }
}
