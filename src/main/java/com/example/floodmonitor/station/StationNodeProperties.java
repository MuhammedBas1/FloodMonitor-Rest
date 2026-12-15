package com.example.floodmonitor.station;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "station")
@Data
public class StationNodeProperties {
    private String id = "ST-001";
    private String name = "Station Vienna";
    private String river = "Donau";
    private double latitude = 48.2082;
    private double longitude = 16.3738;
    private double normalWaterLevel = 200.0;
    private double warningWaterLevel = 300.0;
    private double criticalWaterLevel = 400.0;
    private boolean active = true;
}
