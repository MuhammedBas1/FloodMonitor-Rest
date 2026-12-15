package com.example.floodmonitor.model;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

import java.time.LocalDateTime;

@JacksonXmlRootElement(localName = "station")
@JsonInclude(JsonInclude.Include.NON_NULL)
public class Station {

    private String id;
    private String name;
    private String river;
    private Location location;
    private double normalWaterLevel;
    private double warningWaterLevel;
    private double criticalWaterLevel;

    @JsonProperty("isActive")
    private boolean isActive;

    // Interne Betriebsdaten (nur fuer ADMIN sichtbar, fuer VIEWER ausgeblendet)
    private String stationUrl;
    private String pollingStatus;
    private LocalDateTime lastPolledAt;

    public Station() {}

    public Station(String id, String name, String river, Location location,
                   double normalWaterLevel, double warningWaterLevel,
                   double criticalWaterLevel, boolean isActive) {
        this.id = id;
        this.name = name;
        this.river = river;
        this.location = location;
        this.normalWaterLevel = normalWaterLevel;
        this.warningWaterLevel = warningWaterLevel;
        this.criticalWaterLevel = criticalWaterLevel;
        this.isActive = isActive;
    }

    /**
     * Gibt eine bereinigte Kopie ohne interne Betriebs-/Infrastrukturdaten fuer die Rolle VIEWER zurueck.
     */
    public Station copyForViewer() {
        return new Station(
                id,
                name,
                river,
                location == null ? null : new Location(location.getLatitude(), location.getLongitude()),
                normalWaterLevel,
                warningWaterLevel,
                criticalWaterLevel,
                isActive
        );
    }

    public String getId() { return id; }
    public void setId(String id) { this.id = id; }
    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getRiver() { return river; }
    public void setRiver(String river) { this.river = river; }
    public Location getLocation() { return location; }
    public void setLocation(Location location) { this.location = location; }
    public double getNormalWaterLevel() { return normalWaterLevel; }
    public void setNormalWaterLevel(double normalWaterLevel) { this.normalWaterLevel = normalWaterLevel; }
    public double getWarningWaterLevel() { return warningWaterLevel; }
    public void setWarningWaterLevel(double warningWaterLevel) { this.warningWaterLevel = warningWaterLevel; }
    public double getCriticalWaterLevel() { return criticalWaterLevel; }
    public void setCriticalWaterLevel(double criticalWaterLevel) { this.criticalWaterLevel = criticalWaterLevel; }

    @JsonProperty("isActive")
    public boolean isActive() { return isActive; }

    @JsonProperty("isActive")
    public void setActive(boolean active) { isActive = active; }

    public String getStationUrl() { return stationUrl; }
    public void setStationUrl(String stationUrl) { this.stationUrl = stationUrl; }
    public String getPollingStatus() { return pollingStatus; }
    public void setPollingStatus(String pollingStatus) { this.pollingStatus = pollingStatus; }
    public LocalDateTime getLastPolledAt() { return lastPolledAt; }
    public void setLastPolledAt(LocalDateTime lastPolledAt) { this.lastPolledAt = lastPolledAt; }
}