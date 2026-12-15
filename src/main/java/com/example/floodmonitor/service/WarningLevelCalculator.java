package com.example.floodmonitor.service;

import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.WarningLevel;
import org.springframework.stereotype.Component;

/**
 * Zentrale serverseitige Warnstufenberechnung.
 * Wird von der Simulation, den Messstations-Prozessen und der Zentrale verwendet.
 */
@Component
public class WarningLevelCalculator {

    public WarningLevel calculate(Station station, Double waterLevel) {
        if (station == null || waterLevel == null || Double.isNaN(waterLevel) || waterLevel < 0) {
            return WarningLevel.UNKNOWN;
        }
        if (waterLevel >= station.getCriticalWaterLevel()) {
            return WarningLevel.CRITICAL;
        }
        if (waterLevel >= station.getWarningWaterLevel()) {
            return WarningLevel.WARNING;
        }
        return WarningLevel.NORMAL;
    }
}
