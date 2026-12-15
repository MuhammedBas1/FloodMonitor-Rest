package com.example.floodmonitor.central;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlElementWrapper;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/**
 * Zusammengefuehrte Datenstruktur der Zentrale ueber alle angebundenen Messstationen.
 */
@JacksonXmlRootElement(localName = "centralOverview")
@Data
@AllArgsConstructor
@NoArgsConstructor
public class CentralOverview {
    private LocalDateTime generatedAt;
    private String mode;
    private int totalStations;
    private int onlineStations;
    private int offlineStations;
    private long warningStations;
    private long criticalStations;

    @JacksonXmlElementWrapper(localName = "stations")
    @JacksonXmlProperty(localName = "stationSnapshot")
    private List<StationPollingState> stations = new ArrayList<>();
}
