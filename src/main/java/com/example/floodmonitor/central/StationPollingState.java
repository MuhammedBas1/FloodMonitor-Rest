package com.example.floodmonitor.central;

import com.example.floodmonitor.model.Measurement;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

@JacksonXmlRootElement(localName = "stationSnapshot")
@JsonInclude(JsonInclude.Include.NON_NULL)
@Data
@AllArgsConstructor
@NoArgsConstructor
public class StationPollingState {
    private String stationId;
    private String stationName;
    private String river;
    private String stationUrl;

    @JsonProperty("isActive")
    private boolean isActive;

    private String pollingStatus;
    private LocalDateTime lastPolledAt;
    private LocalDateTime lastSuccessfulSyncAt;
    private int totalMeasurementsCollected;
    private int consecutiveFailures;
    private String lastError;
    private Measurement latestMeasurement;
}
