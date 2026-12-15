package com.example.floodmonitor.model;

import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;
import lombok.Data;
import lombok.NoArgsConstructor;

@JacksonXmlRootElement(localName = "stationPatch")
@Data
@NoArgsConstructor
public class StationPatchRequest {
    private String name;
    private String river;
    private Location location;
    private Double normalWaterLevel;
    private Double warningWaterLevel;
    private Double criticalWaterLevel;

    @JsonProperty("isActive")
    private Boolean isActive;

    private String stationUrl;
}
