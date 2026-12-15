package com.example.floodmonitor;

import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.security.AuditLogService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
public class SecurityRbacTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private StationRepository stationRepository;

    @Autowired
    private MeasurementRepository measurementRepository;

    @Autowired
    private AuditLogService auditLogService;

    @BeforeEach
    void setUp() {
        stationRepository.seedDefaultStations();
        measurementRepository.clear();
        auditLogService.clear();
    }

    private String loginAndGetJwt(String username, String password) throws Exception {
        String body = "{\"username\":\"" + username + "\",\"password\":\"" + password + "\"}";
        MvcResult result = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .accept(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.get("token").asText();
    }

    @Test
    void unauthentifizierterZugriffLiefert401InJsonUndXml() throws Exception {
        mockMvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));

        mockMvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isUnauthorized())
                .andExpect(xpath("/error/status").string("401"));
    }

    @Test
    void loginMitUngueltigenZugangsdatenLiefert401() throws Exception {
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"username\":\"test-admin\",\"password\":\"falsch\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void viewerDarfAktiveStationenLesenAberKeineAdminAktionenOderInaktiveStationen() throws Exception {
        String viewerJwt = loginAndGetJwt("test-viewer", "viewer-test-pass-only");

        // Darf /auth/me abrufen
        mockMvc.perform(get("/api/v1/auth/me")
                        .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.role").value("VIEWER"));

        // Sieht nur aktive Stationen (4 von 5, ST-005 ist inaktiv)
        mockMvc.perform(get("/api/v1/stations")
                        .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stations.length()").value(4));

        // Direkter Zugriff auf inaktive Station ST-005 -> 403 Forbidden
        mockMvc.perform(get("/api/v1/stations/ST-005")
                        .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));

        // Admin-Endpunkte fuer VIEWER gesperrt -> 403 Forbidden
        mockMvc.perform(post("/api/v1/stations")
                        .header("Authorization", "Bearer " + viewerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"id\":\"ST-099\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(patch("/api/v1/stations/ST-001")
                        .header("Authorization", "Bearer " + viewerJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"isActive\":false}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/stations/ST-001")
                        .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isForbidden());

        mockMvc.perform(get("/api/v1/central/overview")
                        .header("Authorization", "Bearer " + viewerJwt)
                        .accept(MediaType.APPLICATION_XML))
                .andExpect(status().isForbidden())
                .andExpect(xpath("/error/status").string("403"));

        mockMvc.perform(get("/api/v1/admin/audit")
                        .header("Authorization", "Bearer " + viewerJwt))
                .andExpect(status().isForbidden());
    }

    @Test
    void adminDarfStationenVerwaltenUndZentraleSowieAuditEinsehen() throws Exception {
        String adminJwt = loginAndGetJwt("test-admin", "admin-test-pass-only");

        // Admin sieht alle 5 Stationen (inkl. inaktiver ST-005)
        mockMvc.perform(get("/api/v1/stations")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stations.length()").value(5));

        // Neue Station anlegen -> 201 Created
        String newStationJson = """
                {
                  "id": "ST-010",
                  "name": "Station Bregenz",
                  "river": "Rhein",
                  "location": { "latitude": 47.5031, "longitude": 9.7471 },
                  "normalWaterLevel": 150.0,
                  "warningWaterLevel": 250.0,
                  "criticalWaterLevel": 350.0,
                  "isActive": true
                }
                """;
        mockMvc.perform(post("/api/v1/stations")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newStationJson))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/stations/ST-010"))
                .andExpect(jsonPath("$.id").value("ST-010"));

        // Doppelte ID -> 409 Conflict
        mockMvc.perform(post("/api/v1/stations")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(newStationJson))
                .andExpect(status().isConflict());

        // Ungueltige Schwellwerte (critical <= warning) -> 400 Bad Request
        mockMvc.perform(patch("/api/v1/stations/ST-010")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"warningWaterLevel\": 300.0, \"criticalWaterLevel\": 280.0}"))
                .andExpect(status().isBadRequest());

        // SSRF-Schutz: fremder Host in stationUrl -> 400 Bad Request
        mockMvc.perform(patch("/api/v1/stations/ST-010")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"stationUrl\": \"http://169.254.169.254/latest/meta-data\"}"))
                .andExpect(status().isBadRequest());

        // Gueltiges PATCH -> 200 OK
        mockMvc.perform(patch("/api/v1/stations/ST-010")
                        .header("Authorization", "Bearer " + adminJwt)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"warningWaterLevel\": 270.0, \"criticalWaterLevel\": 370.0, \"isActive\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warningWaterLevel").value(270.0))
                .andExpect(jsonPath("$.isActive").value(false));

        // Central Overview abrufbar
        mockMvc.perform(get("/api/v1/central/overview")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalStations").value(6));

        // Station loeschen -> 204 No Content
        mockMvc.perform(delete("/api/v1/stations/ST-010")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isNoContent());

        // Audit-Log dokumentiert CREATE, UPDATE, DELETE
        mockMvc.perform(get("/api/v1/admin/audit")
                        .header("Authorization", "Bearer " + adminJwt))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.entries.length()").value(3))
                .andExpect(jsonPath("$.entries[0].action").value("DELETE_STATION"));
    }

    @Test
    void httpBasicAuthFunktioniertFuerCliClients() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001")
                        .with(httpBasic("test-viewer", "viewer-test-pass-only"))
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ST-001"));
    }
}
