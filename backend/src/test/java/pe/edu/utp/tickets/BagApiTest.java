package pe.edu.utp.tickets;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.io.ByteArrayInputStream;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import pe.edu.utp.tickets.notification.Notification;
import pe.edu.utp.tickets.notification.NotificationRepository;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
class BagApiTest {

    private static final AtomicLong SEQ = new AtomicLong(System.nanoTime() % 100_000_000L);
    private static final LocalDate TODAY = LocalDate.now(ZoneId.of("America/Lima"));
    private static final LocalDate MONTH_START = TODAY.withDayOfMonth(1);
    private static final LocalDate MONTH_END = TODAY.withDayOfMonth(TODAY.lengthOfMonth());

    @Autowired
    private MockMvc mvc;

    @Autowired
    private ObjectMapper json;

    @Autowired
    private NotificationRepository notifications;

    private String team;
    private long companyId;
    private long ticketId;
    private String clientToken;

    /** A fresh company with its own client and ticket, so bag usage never mixes between tests. */
    @BeforeEach
    void setUp() throws Exception {
        team = token("equipo@demo.local", "Demo2026!");
        long n = SEQ.incrementAndGet();
        companyId = idOf(send(team, post("/api/companies"),
                "{\"ruc\":\"20" + String.format("%09d", n) + "\",\"name\":\"Empresa Bolsa " + n + "\"}"));
        String email = "bolsa" + n + "@cliente.pe";
        var user = new LinkedHashMap<String, Object>();
        user.put("name", "Cliente " + n);
        user.put("email", email);
        user.put("role", "CLIENTE");
        user.put("companyId", companyId);
        user.put("password", "Bolsa2026");
        send(team, post("/api/users"), json.writeValueAsString(user)).andExpect(status().isCreated());
        clientToken = token(email, "Bolsa2026");
        ticketId = idOf(send(clientToken, post("/api/tickets"),
                "{\"title\":\"Bolsa\",\"description\":\"Detalle\",\"severity\":\"MEDIA\"}"));
    }

    @Test
    void bagsAreValidatedAndCannotOverlap() throws Exception {
        send(team, post("/api/bags"), bag("Mal", 600, MONTH_END, MONTH_START))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("La vigencia debe terminar el mismo día o después de empezar"));
        long id = idOf(send(team, post("/api/bags"), bag("Bolsa del mes", 600, MONTH_START, MONTH_END))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("VIGENTE"))
                .andExpect(jsonPath("$.remainingMinutes").value(600)));
        send(team, post("/api/bags"), bag("Cruzada", 300, TODAY, TODAY.plusMonths(1)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(org.hamcrest.Matchers.startsWith("Se cruza con la bolsa «Bolsa del mes»")));
        send(team, put("/api/bags/" + id), bag("Bolsa del mes ampliada", 900, MONTH_START, MONTH_END))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purchasedMinutes").value(900));

        send(clientToken, post("/api/bags"), bag("Propia", 600, MONTH_END.plusDays(1), MONTH_END.plusDays(30)))
                .andExpect(status().isForbidden());
    }

    @Test
    void consumptionCountsOnlyBillableHoursAndOverflowBeyondTheBag() throws Exception {
        send(team, post("/api/bags"), bag("Bolsa chica", 120, MONTH_START, MONTH_END)).andExpect(status().isCreated());
        logHours(90, true);
        logHours(60, false);
        logHours(60, true);

        JsonNode bag = read(clientToken, get("/api/bags")).get(0);
        assertThat(bag.get("consumedMinutes").asLong()).isEqualTo(150);
        assertThat(bag.get("remainingMinutes").asLong()).isZero();
        assertThat(bag.get("overflowMinutes").asLong()).isEqualTo(30);
        assertThat(bag.get("usagePercent").asInt()).isEqualTo(125);
    }

    @Test
    void clientsOnlySeeTheirOwnCompanysBags() throws Exception {
        send(team, post("/api/bags"), bag("Bolsa propia", 600, MONTH_START, MONTH_END)).andExpect(status().isCreated());

        JsonNode own = read(clientToken, get("/api/bags?companyId=1"));
        assertThat(own.findValuesAsText("companyId")).containsOnly(String.valueOf(companyId));
        JsonNode demo = read(token("cliente@demo.local", "Demo2026!"), get("/api/bags"));
        assertThat(demo.findValuesAsText("companyId")).doesNotContain(String.valueOf(companyId));
    }

    @Test
    void crossingEightyAndOneHundredPercentWarnsOnceEach() throws Exception {
        long bagId = idOf(send(team, post("/api/bags"), bag("Bolsa avisos", 120, MONTH_START, MONTH_END)));
        logHours(60, true);   // 50 %
        logHours(45, true);   // 87.5 % → 80 % warning
        logHours(15, true);   // 100 % → exhausted warning
        logHours(15, true);   // over 100 %: no new warning

        List<Notification> sent = awaitBagNotifications(bagId, 2);
        assertThat(sent).extracting(Notification::getKind).containsOnly("BAG_80", "BAG_100");
        // The company's client is told, and so is the team.
        assertThat(sent).extracting(Notification::getRecipientEmail).contains("equipo@demo.local");
        assertThat(sent.stream().filter(n -> n.getKind().equals("BAG_80")).map(Notification::getRecipientEmail).distinct())
                .hasSameSizeAs(sent.stream().filter(n -> n.getKind().equals("BAG_100")).map(Notification::getRecipientEmail).distinct().toList());
    }

    @Test
    void settlementSplitsBagAndOverflowAndExportsExcel() throws Exception {
        send(team, post("/api/bags"), bag("Bolsa liquidación", 60, MONTH_START, MONTH_END)).andExpect(status().isCreated());
        logHours(45, true);
        logHours(30, true);   // 15 in the bag, 15 overflow
        logHours(30, false);  // not billable

        String month = YearMonth.from(TODAY).toString();
        JsonNode settlement = read(team, get("/api/settlements?companyId=" + companyId + "&month=" + month));
        JsonNode totals = settlement.get("totals");
        assertThat(totals.get("totalMinutes").asLong()).isEqualTo(105);
        assertThat(totals.get("billableMinutes").asLong()).isEqualTo(75);
        assertThat(totals.get("nonBillableMinutes").asLong()).isEqualTo(30);
        assertThat(totals.get("bagMinutes").asLong()).isEqualTo(60);
        assertThat(totals.get("overflowMinutes").asLong()).isEqualTo(15);
        assertThat(settlement.get("rows")).hasSize(3);
        assertThat(settlement.get("bags").get(0).get("name").asText()).isEqualTo("Bolsa liquidación");

        // A client asking for another company still gets its own.
        JsonNode forClient = read(clientToken, get("/api/settlements?companyId=1&month=" + month));
        assertThat(forClient.get("companyId").asLong()).isEqualTo(companyId);

        byte[] file = send(team, get("/api/settlements/export.xlsx?companyId=" + companyId + "&month=" + month), null)
                .andExpect(status().isOk())
                .andExpect(content().contentType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .andExpect(header().string("Content-Disposition", org.hamcrest.Matchers.containsString("liquidacion-20")))
                .andReturn().getResponse().getContentAsByteArray();
        try (var workbook = new XSSFWorkbook(new ByteArrayInputStream(file))) {
            assertThat(workbook.getSheet("Resumen").getRow(0).getCell(0).getStringCellValue())
                    .startsWith("Liquidación de horas · Empresa Bolsa");
            var detail = workbook.getSheet("Detalle");
            assertThat(detail.getLastRowNum()).isEqualTo(4); // header + 3 rows + totals
            assertThat(detail.getRow(4).getCell(9).getNumericCellValue()).isEqualTo(0.25); // 15 min overflow
        }
    }

    @Test
    void billableHoursWithoutABagAreOverflow() throws Exception {
        logHours(60, true);

        JsonNode settlement = read(team, get("/api/settlements?companyId=" + companyId + "&month="
                + YearMonth.from(TODAY)));
        assertThat(settlement.get("bags")).isEmpty();
        assertThat(settlement.get("totals").get("overflowMinutes").asLong()).isEqualTo(60);
        assertThat(settlement.get("rows").get(0).get("bagName").asText()).isEqualTo("Sin bolsa");
    }

    private void logHours(int minutes, boolean billable) throws Exception {
        send(team, post("/api/tickets/" + ticketId + "/time-entries"), json.writeValueAsString(Map.of(
                "workDate", TODAY.toString(), "minutes", minutes, "description", "Trabajo", "billable", billable)))
                .andExpect(status().isCreated());
    }

    private List<Notification> awaitBagNotifications(long bagId, int kinds) throws InterruptedException {
        Instant deadline = Instant.now().plus(Duration.ofSeconds(5));
        List<Notification> found = List.of();
        while (Instant.now().isBefore(deadline)) {
            found = notifications.findByBagIdOrderByIdAsc(bagId);
            if (found.stream().map(Notification::getKind).distinct().count() >= kinds) {
                Thread.sleep(300); // let a possible duplicate show up before asserting there is none
                return notifications.findByBagIdOrderByIdAsc(bagId);
            }
            Thread.sleep(100);
        }
        return found;
    }

    private String bag(String name, int minutes, LocalDate from, LocalDate to) throws Exception {
        return json.writeValueAsString(Map.of("companyId", companyId, "name", name, "minutes", minutes,
                "startsOn", from.toString(), "endsOn", to.toString()));
    }

    private ResultActions send(String token, MockHttpServletRequestBuilder request, String body) throws Exception {
        request.header("Authorization", "Bearer " + token);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(body);
        }
        return mvc.perform(request);
    }

    private JsonNode read(String token, MockHttpServletRequestBuilder request) throws Exception {
        return json.readTree(send(token, request, null).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString());
    }

    private long idOf(ResultActions result) throws Exception {
        return json.readTree(result.andReturn().getResponse().getContentAsString()).get("id").asLong();
    }

    private String token(String email, String password) throws Exception {
        var response = mvc.perform(post("/api/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("email", email, "password", password))))
                .andExpect(status().isOk())
                .andReturn()
                .getResponse();
        return json.readTree(response.getContentAsString()).get("token").asText();
    }
}
