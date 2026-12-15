package com.example.floodmonitor;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.service.SimulationService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.time.LocalDateTime;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@WithMockUser(username = "test-viewer", roles = "VIEWER")
public class FloodMonitorTests {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private StationRepository stationRepository;

    @Autowired
    private MeasurementRepository measurementRepository;

    @BeforeEach
    void setUp() {
        stationRepository.seedDefaultStations();
        measurementRepository.clear();
        // Deterministische Testdaten (Simulation ist in Tests deaktiviert)
        measurementRepository.save(measurement("ST-001", LocalDateTime.of(2026, 5, 1, 8, 0), 100.0, WarningLevel.NORMAL));
        measurementRepository.save(measurement("ST-001", LocalDateTime.of(2026, 5, 1, 10, 0), 350.0, WarningLevel.WARNING));
        measurementRepository.save(measurement("ST-001", LocalDateTime.of(2026, 5, 1, 12, 0), 450.0, WarningLevel.CRITICAL));
        measurementRepository.save(measurement("ST-001", LocalDateTime.of(2026, 5, 1, 14, 0), 210.0, WarningLevel.NORMAL));
        measurementRepository.save(measurement("ST-001", LocalDateTime.of(2026, 5, 1, 16, 0), 420.0, WarningLevel.CRITICAL));
    }

    private Measurement measurement(String stationId, LocalDateTime time, double waterLevel, WarningLevel level) {
        Measurement m = new Measurement();
        m.setId(UUID.randomUUID().toString());
        m.setStationId(stationId);
        m.setTimestamp(time);
        m.setWaterLevel(waterLevel);
        m.setFlowRate(waterLevel * 2);
        m.setRainfall(0);
        m.setTemperature(15);
        m.setBatteryLevel(100);
        m.setStatus(StationStatus.ONLINE);
        m.setWarningLevel(level);
        return m;
    }

    @Test
    void alleStationenAlsJson() throws Exception {
        mockMvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.stations").isArray())
                .andExpect(jsonPath("$.pagination.totalElements").value(4)); // VIEWER sieht 4 aktive Stationen
    }

    @Test
    void alleStationenAlsXml() throws Exception {
        mockMvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(xpath("/stations/station").exists())
                .andExpect(xpath("/stations/pagination/totalElements").string("4"));
    }

    @Test
    void existierendeStation() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ST-001"))
                .andExpect(jsonPath("$.isActive").value(true));
    }

    @Test
    void unbekannteStationLiefert404() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-999").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Station ST-999 wurde nicht gefunden"));
    }

    @Test
    void aktuellsterMesswert() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements/latest").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationId").value("ST-001"))
                .andExpect(jsonPath("$.waterLevel").value(420.0))
                .andExpect(jsonPath("$.warningLevel").value("CRITICAL"));
    }

    @Test
    void filterungNachZeitraum() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("from", "2026-05-01T09:00:00")
                        .param("to", "2026-05-01T11:00:00")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(1))
                .andExpect(jsonPath("$.measurements[0].warningLevel").value("WARNING"));
    }

    @Test
    void ungueltigerZeitraumFromNachToLiefert400() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("from", "2026-05-01T12:00:00")
                        .param("to", "2026-05-01T08:00:00")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400));
    }

    @Test
    void ungueltigesDatumsformatLiefert400() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("from", "01.05.2026")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void warnstufeNormal() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("warningLevel", "NORMAL")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(2))
                .andExpect(jsonPath("$.measurements[0].warningLevel").value("NORMAL"));
    }

    @Test
    void warnstufeWarning() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("warningLevel", "WARNING")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(1))
                .andExpect(jsonPath("$.measurements[0].warningLevel").value("WARNING"));
    }

    @Test
    void warnstufeCritical() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("warningLevel", "CRITICAL")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(2))
                .andExpect(jsonPath("$.measurements[0].warningLevel").value("CRITICAL"));
    }

    @Test
    void warnstufenBerechnungServerseitig() {
        SimulationService simulation = new SimulationService(stationRepository, measurementRepository);
        Station station = stationRepository.findById("ST-001").orElseThrow();

        assertEquals(WarningLevel.NORMAL, simulation.calculateWarningLevel(station, 100.0));
        assertEquals(WarningLevel.WARNING, simulation.calculateWarningLevel(station, station.getWarningWaterLevel()));
        assertEquals(WarningLevel.CRITICAL, simulation.calculateWarningLevel(station, station.getCriticalWaterLevel()));
    }

    @Test
    void nichtUnterstuetztesFormatLiefert406() throws Exception {
        mockMvc.perform(get("/api/v1/stations").accept("application/pdf"))
                .andExpect(status().isNotAcceptable())
                .andExpect(jsonPath("$.status").value(406));
    }

    @Test
    void maximalesLimitErlaubt() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("limit", "1000")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pagination.size").value(1000));
    }

    @Test
    void limitUeberschrittenLiefert400() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("limit", "1001")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void negativerLimitLiefert400() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("limit", "-5")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    /* ---------- Neue Tests: Paginierung & Chronologische Sortierung ---------- */

    @Test
    void paginierungAbsteigendChronologischJson() throws Exception {
        // Seite 0 mit Groesse 2, DESC: 16:00 (420.0) und 14:00 (210.0)
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "desc")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(2))
                .andExpect(jsonPath("$.measurements[0].waterLevel").value(420.0))
                .andExpect(jsonPath("$.measurements[1].waterLevel").value(210.0))
                .andExpect(jsonPath("$.pagination.page").value(0))
                .andExpect(jsonPath("$.pagination.size").value(2))
                .andExpect(jsonPath("$.pagination.totalElements").value(5))
                .andExpect(jsonPath("$.pagination.totalPages").value(3))
                .andExpect(jsonPath("$.pagination.sort").value("desc"))
                .andExpect(jsonPath("$.pagination.hasNext").value(true))
                .andExpect(jsonPath("$.pagination.hasPrevious").value(false))
                .andExpect(jsonPath("$.pagination.first").value(true))
                .andExpect(jsonPath("$.pagination.last").value(false));

        // Letzte Seite (Seite 2) mit Groesse 2, DESC: 08:00 (100.0)
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("page", "2")
                        .param("size", "2")
                        .param("sort", "desc")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(1))
                .andExpect(jsonPath("$.measurements[0].waterLevel").value(100.0))
                .andExpect(jsonPath("$.pagination.hasNext").value(false))
                .andExpect(jsonPath("$.pagination.hasPrevious").value(true))
                .andExpect(jsonPath("$.pagination.last").value(true));
    }

    @Test
    void paginierungAufsteigendChronologischXml() throws Exception {
        // Seite 0 mit Groesse 2, ASC: 08:00 (100.0) und 10:00 (350.0)
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "asc")
                        .accept(MediaType.APPLICATION_XML))
                .andExpect(status().isOk())
                .andExpect(xpath("count(/measurements/measurement)").number(2.0))
                .andExpect(xpath("/measurements/measurement[1]/waterLevel").string("100.0"))
                .andExpect(xpath("/measurements/measurement[2]/waterLevel").string("350.0"))
                .andExpect(xpath("/measurements/pagination/sort").string("asc"))
                .andExpect(xpath("/measurements/pagination/totalElements").string("5"))
                .andExpect(xpath("/measurements/pagination/totalPages").string("3"))
                .andExpect(xpath("/measurements/pagination/hasNext").string("true"));
    }

    @Test
    void ungueltigePaginierungsUndSortierParameterLiefern400() throws Exception {
        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("page", "-1")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("sort", "sideways")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());

        mockMvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("size", "10")
                        .param("limit", "20")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isBadRequest());
    }

    @Test
    void alertsPaginiertUndSortiert() throws Exception {
        mockMvc.perform(get("/api/v1/alerts")
                        .param("page", "0")
                        .param("size", "2")
                        .param("sort", "asc")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.measurements.length()").value(2))
                .andExpect(jsonPath("$.measurements[0].warningLevel").value("WARNING"))
                .andExpect(jsonPath("$.pagination.totalElements").value(3))
                .andExpect(jsonPath("$.pagination.totalPages").value(2));
    }
}