package com.example.floodmonitor;

import com.example.floodmonitor.security.StationTokenAuthFilter;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest
@AutoConfigureMockMvc
@TestPropertySource(properties = {
        "floodmonitor.mode=station",
        "simulation.enabled=true",
        "simulation.interval=600000",
        "central.polling.enabled=false",
        "station.id=ST-101",
        "station.name=Test Station Passau",
        "station.river=Donau",
        "station.normal-water-level=190.0",
        "station.warning-water-level=290.0",
        "station.critical-water-level=390.0",
        "station.active=true",
        "floodmonitor.security.station-token=station-secret-123"
})
public class StationNodeTests {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void ohneStationTokenLiefert401() throws Exception {
        mockMvc.perform(get("/station/info").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
    }

    @Test
    void mitFalscherStationTokenLiefert401() throws Exception {
        mockMvc.perform(get("/station/info")
                        .header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "wrong-token")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void stationProzessLiefertInfoMesswerteUndNimmtConfigUpdateAn() throws Exception {
        mockMvc.perform(get("/station/info")
                        .header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "station-secret-123")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value("ST-101"))
                .andExpect(jsonPath("$.river").value("Donau"))
                .andExpect(jsonPath("$.isActive").value(true));

        mockMvc.perform(get("/station/measurements/latest")
                        .header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "station-secret-123")
                        .accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.stationId").value("ST-101"));

        mockMvc.perform(get("/station/measurements")
                        .header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "station-secret-123")
                        .accept(MediaType.APPLICATION_XML))
                .andExpect(status().isOk())
                .andExpect(xpath("/measurements/measurement/stationId").string("ST-101"));

        mockMvc.perform(patch("/station/config")
                        .header(StationTokenAuthFilter.STATION_TOKEN_HEADER, "station-secret-123")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"warningWaterLevel\": 310.0, \"criticalWaterLevel\": 410.0, \"isActive\": false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.warningWaterLevel").value(310.0))
                .andExpect(jsonPath("$.isActive").value(false));
    }
}
