package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AdminApiTest {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 1_000_000_000L);

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Test
    void companiesAreValidatedAndUnique() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String ruc = newRuc();

        send(team, post("/api/companies"), "{\"ruc\":\"123\",\"name\":\"X\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fields.ruc").value("El RUC debe tener 11 dígitos y empezar con 10 o 20"));
        long id = idOf(send(team, post("/api/companies"), "{\"ruc\":\"" + ruc + "\",\"name\":\"  Minera   Sur  \"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.name").value("Minera Sur")));
        send(team, post("/api/companies"), "{\"ruc\":\"" + ruc + "\",\"name\":\"Otra\"}")
                .andExpect(status().isConflict());
        send(team, put("/api/companies/" + id), "{\"ruc\":\"" + ruc + "\",\"name\":\"Minera Sur S.A.\"}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Minera Sur S.A."));

        String client = token("cliente@demo.local", "Demo2026!");
        send(client, post("/api/companies"), "{\"ruc\":\"" + newRuc() + "\",\"name\":\"X\"}")
                .andExpect(status().isForbidden());
    }

    @Test
    void createdClientCanSignInAndDuplicatesOrWeakPasswordsAreRejected() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String email = "nuevo" + SEQ.incrementAndGet() + "@empresa.pe";

        send(team, post("/api/users"), user("Ana Ruiz", email, "CLIENTE", 1L, "corta"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.containsString("al menos una letra")));
        send(team, post("/api/users"), user("Ana Ruiz", email, "CLIENTE", null, "Segura2026"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Selecciona la empresa del cliente"));
        send(team, post("/api/users"), user("Ana Ruiz", email.toUpperCase(), "CLIENTE", 1L, "Segura2026"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.companyName").value("Andina Industrial S.A.C."))
                .andExpect(jsonPath("$.active").value(true));
        send(team, post("/api/users"), user("Otra", email, "CLIENTE", 1L, "Segura2026"))
                .andExpect(status().isConflict());

        String created = token(email, "Segura2026");
        mvc.perform(get("/api/tickets").header("Authorization", "Bearer " + created)).andExpect(status().isOk());
    }

    @Test
    void deactivatedAccountCannotSignInAndItsOpenSessionStops() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String email = "baja" + SEQ.incrementAndGet() + "@empresa.pe";
        long id = idOf(send(team, post("/api/users"), user("Luis Baja", email, "CLIENTE", 1L, "Segura2026"))
                .andExpect(status().isCreated()));
        String session = token(email, "Segura2026");

        send(team, put("/api/users/" + id + "/status"), "{\"active\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.active").value(false));

        mvc.perform(get("/api/tickets").header("Authorization", "Bearer " + session))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Tu cuenta está desactivada"));
        login(email, "Segura2026").andExpect(status().isForbidden());

        send(team, put("/api/users/" + id + "/status"), "{\"active\":true}").andExpect(status().isOk());
        login(email, "Segura2026").andExpect(status().isOk());
    }

    @Test
    void teamCannotLockItselfOut() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        long self = json.readTree(login("equipo@demo.local", "Demo2026!").andReturn().getResponse().getContentAsString())
                .get("user").get("id").asLong();

        send(team, put("/api/users/" + self + "/status"), "{\"active\":false}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("No puedes desactivar tu propia cuenta"));
        send(team, put("/api/users/" + self), user("Equipo TechConsulting", "equipo@demo.local", "CLIENTE", 1L, null))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("No puedes cambiar tu propio rol"));
    }

    @Test
    void consultantWithActiveTicketsMustHandThemOverFirst() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String email = "consultor" + SEQ.incrementAndGet() + "@techconsulting.pe";
        long id = idOf(send(team, post("/api/users"), user("Carla Vega", email, "INTERNO", null, "Segura2026"))
                .andExpect(status().isCreated()));
        long ticket = idOf(send(token("cliente@demo.local", "Demo2026!"), post("/api/tickets"),
                "{\"title\":\"Traspaso\",\"description\":\"Detalle\",\"severity\":\"BAJA\"}"));
        send(team, put("/api/tickets/" + ticket + "/assignee"), "{\"assigneeId\":" + id + "}")
                .andExpect(status().isOk());

        send(team, put("/api/users/" + id + "/status"), "{\"active\":false}")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Tiene 1 ticket activo asignado. Reasígnalos antes de continuar"));

        send(team, put("/api/tickets/" + ticket + "/assignee"), "{\"assigneeId\":null}").andExpect(status().isOk());
        send(team, put("/api/users/" + id + "/status"), "{\"active\":false}").andExpect(status().isOk());

        // A deactivated consultant is no longer offered nor accepted as responsible.
        JsonNode agents = json.readTree(send(team, get("/api/users/agents"), null).andReturn().getResponse()
                .getContentAsString());
        assertThat(agents.findValuesAsText("name")).doesNotContain("Carla Vega");
        send(team, put("/api/tickets/" + ticket + "/assignee"), "{\"assigneeId\":" + id + "}")
                .andExpect(status().isBadRequest());
    }

    @Test
    void roleChangeInvalidatesTheOldToken() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String email = "cambio" + SEQ.incrementAndGet() + "@techconsulting.pe";
        long id = idOf(send(team, post("/api/users"), user("Rosa Cambio", email, "INTERNO", null, "Segura2026"))
                .andExpect(status().isCreated()));
        String oldToken = token(email, "Segura2026");

        send(team, put("/api/users/" + id), user("Rosa Cambio", email, "CLIENTE", 1L, null))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("CLIENTE"));

        mvc.perform(get("/api/tickets").header("Authorization", "Bearer " + oldToken))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("Tus permisos cambiaron. Inicia sesión nuevamente"));
    }

    @Test
    void usersChangeTheirOwnPasswordAndAdminsCanResetIt() throws Exception {
        String team = token("equipo@demo.local", "Demo2026!");
        String email = "clave" + SEQ.incrementAndGet() + "@empresa.pe";
        long id = idOf(send(team, post("/api/users"), user("Mario Clave", email, "CLIENTE", 1L, "Inicial2026"))
                .andExpect(status().isCreated()));
        String session = token(email, "Inicial2026");

        send(session, put("/api/profile/password"), "{\"currentPassword\":\"Otra2026\",\"newPassword\":\"Nueva2026\"}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Tu contraseña actual no es correcta"));
        send(session, put("/api/profile/password"), "{\"currentPassword\":\"Inicial2026\",\"newPassword\":\"Nueva2026\"}")
                .andExpect(status().isNoContent());
        login(email, "Inicial2026").andExpect(status().isUnauthorized());
        login(email, "Nueva2026").andExpect(status().isOk());

        send(team, put("/api/users/" + id + "/password"), "{\"password\":\"Reset2026\"}")
                .andExpect(status().isNoContent());
        login(email, "Reset2026").andExpect(status().isOk());

        // Only the team manages accounts.
        send(session, get("/api/users"), null).andExpect(status().isForbidden());
    }

    private String user(String name, String email, String role, Long companyId, String password) throws Exception {
        var body = new java.util.LinkedHashMap<String, Object>();
        body.put("name", name);
        body.put("email", email);
        body.put("role", role);
        body.put("companyId", companyId);
        if (password != null) {
            body.put("password", password);
        }
        return json.writeValueAsString(body);
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private long idOf(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private ResultActions login(String email, String password) throws Exception {
        return mvc.perform(post("/api/auth/login")
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("email", email, "password", password))));
    }

    private String token(String email, String password) throws Exception {
        var response = login(email, password).andExpect(status().isOk()).andReturn().getResponse();
        return json.readTree(response.getContentAsString()).get("token").asText();
    }

    private static String newRuc() {
        return "20" + String.format("%09d", SEQ.incrementAndGet() % 1_000_000_000L);
    }
}
