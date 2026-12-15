package com.example.floodmonitor;

import com.example.floodmonitor.central.CentralOverview;
import com.example.floodmonitor.central.CentralPollingService;
import com.example.floodmonitor.central.CentralProperties;
import com.example.floodmonitor.model.*;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.security.SecurityProperties;
import com.example.floodmonitor.security.StationTokenAuthFilter;
import com.example.floodmonitor.service.WarningLevelCalculator;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.SerializationFeature;
import com.fasterxml.jackson.datatype.jsr310.JavaTimeModule;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.*;
import static org.springframework.test.web.client.response.MockRestResponseCreators.*;

/**
 * Testet die verteilte Multi-Prozess-Architektur:
 * Die Zentrale fragt 3 getrennte Messstations-Prozesse per HTTP ab,
 * berechnet Warnstufen autoritativ serverseitig, verhindert Duplikate
 * und fuehrt alle Werte in der zentralen Datenstruktur (CentralOverview) zusammen.
 */
public class DistributedArchitectureTests {

    private ObjectMapper objectMapper;
    private StationRepository stationRepository;
    private MeasurementRepository measurementRepository;
    private CentralProperties centralProperties;
    private SecurityProperties securityProperties;
    private MockRestServiceServer mockServer;
    private CentralPollingService pollingService;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        objectMapper.registerModule(new JavaTimeModule());
        objectMapper.disable(SerializationFeature.WRITE_DATES_AS_TIMESTAMPS);

        stationRepository = new StationRepository();
        measurementRepository = new MeasurementRepository();

        centralProperties = new CentralProperties();
        centralProperties.setStations(List.of(
                "http://localhost:8081",
                "http://localhost:8082",
                "http://localhost:8083"
        ));
        centralProperties.setAllowedStationHosts(List.of("localhost", "127.0.0.1"));

        securityProperties = new SecurityProperties();
        securityProperties.setStationToken("shared-test-secret");

        RestClient.Builder builder = RestClient.builder();
        mockServer = MockRestServiceServer.bindTo(builder).build();
        pollingService = new CentralPollingService(
                centralProperties,
                securityProperties,
                stationRepository,
                measurementRepository,
                new WarningLevelCalculator(),
                builder.build()
        );
    }

    @Test
    void zentraleFragtDreiStationenAbUndAggregiertDatenstruktur() throws Exception {
        Station s1 = new Station("ST-001", "Station Vienna", "Donau", new Location(48.20, 16.37), 200, 300, 400, true);
        Station s2 = new Station("ST-002", "Station Linz", "Donau", new Location(48.30, 14.28), 180, 280, 380, true);
        Station s3 = new Station("ST-003", "Station Salzburg", "Salzach", new Location(47.80, 13.05), 150, 250, 350, true);

        // Station 1 liefert NORMAL (220 cm)
        Measurement m1 = createMeasurement("m-1", "ST-001", 220.0, LocalDateTime.of(2026, 5, 1, 10, 0));
        // Station 2 liefert WARNING (310 cm), obwohl Remote evtl. UNKNOWN gesendet hat -> Zentrale korrigiert!
        Measurement m2 = createMeasurement("m-2", "ST-002", 310.0, LocalDateTime.of(2026, 5, 1, 10, 1));
        m2.setWarningLevel(WarningLevel.UNKNOWN);
        // Station 3 ist temporaer nicht erreichbar (503)

        mockServer.expect(requestTo("http://localhost:8081/station/info"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "shared-test-secret"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(s1), MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("http://localhost:8081/station/measurements?limit=50"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(new MeasurementList(List.of(m1))), MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8082/station/info"))
                .andExpect(method(HttpMethod.GET))
                .andExpect(header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "shared-test-secret"))
                .andRespond(withSuccess(objectMapper.writeValueAsString(s2), MediaType.APPLICATION_JSON));
        mockServer.expect(requestTo("http://localhost:8082/station/measurements?limit=50"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess(objectMapper.writeValueAsString(new MeasurementList(List.of(m2))), MediaType.APPLICATION_JSON));

        mockServer.expect(requestTo("http://localhost:8083/station/info"))
                .andExpect(method(HttpMethod.GET))
                .andRespond(withServiceUnavailable());

        CentralOverview overview = pollingService.pollAllStations();
        mockServer.verify();

        // Aggregierte Datenstruktur pruefen
        assertEquals(3, overview.getTotalStations());
        assertEquals(2, overview.getOnlineStations());
        assertEquals(1, overview.getOfflineStations());
        assertEquals(1, overview.getWarningStations());
        assertEquals(0, overview.getCriticalStations());

        // Station 1 & 2 im Repository gespeichert
        assertTrue(stationRepository.existsById("ST-001"));
        assertTrue(stationRepository.existsById("ST-002"));

        // Serverseitige Warnstufenberechnung in der Zentrale ueberpruefen
        Measurement storedM1 = measurementRepository.findLatestByStationId("ST-001").orElseThrow();
        Measurement storedM2 = measurementRepository.findLatestByStationId("ST-002").orElseThrow();
        assertEquals(WarningLevel.NORMAL, storedM1.getWarningLevel());
        assertEquals(WarningLevel.WARNING, storedM2.getWarningLevel());

        // Idempotenz: nochmaliges Speichern derselben Measurement-ID erzeugt kein Duplikat
        assertFalse(measurementRepository.saveIfAbsent(m1));
        assertEquals(1, measurementRepository.findByStationId("ST-001").size());
    }

    private Measurement createMeasurement(String id, String stationId, double waterLevel, LocalDateTime ts) {
        Measurement m = new Measurement();
        m.setId(id);
        m.setStationId(stationId);
        m.setTimestamp(ts);
        m.setWaterLevel(waterLevel);
        m.setFlowRate(waterLevel * 2.2);
        m.setRainfall(4.0);
        m.setTemperature(14.5);
        m.setBatteryLevel(95);
        m.setStatus(StationStatus.ONLINE);
        m.setWarningLevel(WarningLevel.NORMAL);
        return m;
    }
}
