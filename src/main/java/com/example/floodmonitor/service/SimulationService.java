package com.example.floodmonitor.service;

import com.example.floodmonitor.model.*;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.Random;
import java.util.UUID;

/**
 * Lokaler Simulator fuer den Standalone-Modus.
 * Im verteilten Betrieb (central/station) uebernimmt jeder Messstations-Prozess (StationNodeService)
 * die eigene Simulation unabhaengig.
 */
@Service
@ConditionalOnExpression("'${floodmonitor.mode:standalone}'.equalsIgnoreCase('standalone') and ${simulation.enabled:true}")
public class SimulationService {

    private final StationRepository stationRepository;
    private final MeasurementRepository measurementRepository;
    private final WarningLevelCalculator warningLevelCalculator;
    private final Random random = new Random();

    @Value("${simulation.interval:10000}")
    private long interval;

    public SimulationService(StationRepository stationRepository,
                             MeasurementRepository measurementRepository) {
        this(stationRepository, measurementRepository, new WarningLevelCalculator());
    }

    @Autowired
    public SimulationService(StationRepository stationRepository,
                             MeasurementRepository measurementRepository,
                             WarningLevelCalculator warningLevelCalculator) {
        this.stationRepository = stationRepository;
        this.measurementRepository = measurementRepository;
        this.warningLevelCalculator = warningLevelCalculator;
    }

    @Scheduled(fixedDelayString = "${simulation.interval:10000}")
    public void simulate() {
        for (Station station : stationRepository.findAll()) {
            if (!station.isActive()) {
                continue;
            }
            Measurement last = measurementRepository.findLatestByStationId(station.getId()).orElse(null);
            measurementRepository.save(generateMeasurement(station, last));
        }
    }

    public Measurement generateMeasurement(Station station, Measurement last) {
        Measurement m = new Measurement();
        m.setId(UUID.randomUUID().toString());
        m.setStationId(station.getId());
        m.setTimestamp(LocalDateTime.now());

        double rainfall;
        if (last != null) {
            rainfall = Math.max(0, last.getRainfall() + random.nextGaussian() * 2.0);
        } else {
            rainfall = Math.max(0, random.nextDouble() * 10.0);
        }
        rainfall = Math.min(rainfall, 50.0);
        m.setRainfall(Math.round(rainfall * 10.0) / 10.0);

        double lastWaterLevel = (last != null) ? last.getWaterLevel() : station.getNormalWaterLevel();
        double rainInfluence = m.getRainfall() * 0.5;
        double randomDrift = random.nextGaussian() * 2.0;
        double waterLevel = Math.max(0, lastWaterLevel + rainInfluence + randomDrift);
        m.setWaterLevel(Math.round(waterLevel * 100.0) / 100.0);

        double flowRate = m.getWaterLevel() * (2.0 + random.nextDouble() * 1.5);
        m.setFlowRate(Math.round(flowRate * 10.0) / 10.0);

        double lastTemp = (last != null) ? last.getTemperature() : 15.0;
        double temperature = Math.max(-20.0, Math.min(45.0, lastTemp + random.nextGaussian() * 0.3));
        m.setTemperature(Math.round(temperature * 10.0) / 10.0);

        int lastBattery = (last != null) ? last.getBatteryLevel() : 100;
        int batteryDrain = random.nextInt(3);
        int batteryLevel = Math.max(0, Math.min(100, lastBattery - batteryDrain));
        m.setBatteryLevel(batteryLevel);

        m.setStatus(batteryLevel < 10 ? StationStatus.MAINTENANCE : StationStatus.ONLINE);
        m.setWarningLevel(calculateWarningLevel(station, m.getWaterLevel()));
        return m;
    }

    public WarningLevel calculateWarningLevel(Station station, double waterLevel) {
        return warningLevelCalculator.calculate(station, waterLevel);
    }
}