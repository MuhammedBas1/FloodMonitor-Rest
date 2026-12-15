package com.example.floodmonitor.station;

import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.exception.ResourceNotFoundException;
import com.example.floodmonitor.model.*;
import com.example.floodmonitor.service.WarningLevelCalculator;
import jakarta.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Random;
import java.util.UUID;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

/**
 * Eigenstaendiger Messstations-Prozess (1 JVM-Prozess pro Messstation).
 * Simuliert kontinuierlich realistische Messwerte fuer genau diese eine Station
 * und stellt sie der Zentrale ueber /station/** zur Verfuegung.
 */
@Service
@ConditionalOnProperty(name = "floodmonitor.mode", havingValue = "station")
public class StationNodeService {

    private static final int MAX_LOCAL_HISTORY = 5000;

    private final StationNodeProperties props;
    private final WarningLevelCalculator warningLevelCalculator;
    private final Random random = new Random();
    private final CopyOnWriteArrayList<Measurement> history = new CopyOnWriteArrayList<>();

    @Value("${simulation.enabled:true}")
    private boolean simulationEnabled;

    private volatile Station station;

    public StationNodeService(StationNodeProperties props,
                              WarningLevelCalculator warningLevelCalculator) {
        this.props = props;
        this.warningLevelCalculator = warningLevelCalculator;
    }

    @PostConstruct
    public void init() {
        this.station = new Station(
                props.getId(),
                props.getName(),
                props.getRiver(),
                new Location(props.getLatitude(), props.getLongitude()),
                props.getNormalWaterLevel(),
                props.getWarningWaterLevel(),
                props.getCriticalWaterLevel(),
                props.isActive()
        );
        if (simulationEnabled && station.isActive()) {
            recordSimulatedMeasurement();
        }
    }

    @Scheduled(fixedDelayString = "${simulation.interval:5000}")
    public void scheduledTick() {
        if (!simulationEnabled || station == null || !station.isActive()) {
            return;
        }
        recordSimulatedMeasurement();
    }

    public synchronized Measurement recordSimulatedMeasurement() {
        Measurement last = history.isEmpty() ? null : history.get(history.size() - 1);
        Measurement m = generateMeasurement(station, last);
        history.add(m);
        while (history.size() > MAX_LOCAL_HISTORY) {
            history.remove(0);
        }
        return m;
    }

    public Station getStationInfo() {
        return station;
    }

    public Measurement getLatestMeasurement() {
        if (history.isEmpty()) {
            throw new ResourceNotFoundException("Keine Messung fuer Station " + station.getId() + " vorhanden");
        }
        return history.get(history.size() - 1);
    }

    public List<Measurement> getMeasurements(String sinceStr, Integer limit) {
        LocalDateTime since = null;
        if (sinceStr != null && !sinceStr.isBlank()) {
            try {
                since = LocalDateTime.parse(sinceStr.trim());
            } catch (DateTimeParseException e) {
                throw new BadRequestException("Ungueltiges Datumsformat fuer Parameter 'since'.");
            }
        }
        int effectiveLimit = (limit == null) ? 100 : limit;
        if (effectiveLimit <= 0 || effectiveLimit > 1000) {
            throw new BadRequestException("Parameter 'limit' muss zwischen 1 und 1000 liegen.");
        }

        final LocalDateTime cutoff = since;
        List<Measurement> filtered = history.stream()
                .filter(m -> cutoff == null || m.getTimestamp().isAfter(cutoff))
                .sorted(Comparator.comparing(Measurement::getTimestamp))
                .collect(Collectors.toList());

        if (filtered.size() > effectiveLimit) {
            return filtered.subList(filtered.size() - effectiveLimit, filtered.size());
        }
        return filtered;
    }

    public synchronized Station updateConfig(StationPatchRequest patch) {
        if (patch == null) {
            throw new BadRequestException("Request-Body darf nicht leer sein.");
        }
        double newNormal = patch.getNormalWaterLevel() != null ? patch.getNormalWaterLevel() : station.getNormalWaterLevel();
        double newWarning = patch.getWarningWaterLevel() != null ? patch.getWarningWaterLevel() : station.getWarningWaterLevel();
        double newCritical = patch.getCriticalWaterLevel() != null ? patch.getCriticalWaterLevel() : station.getCriticalWaterLevel();

        if (newNormal < 0 || newWarning <= 0 || newCritical <= 0) {
            throw new BadRequestException("Wasserstand-Schwellwerte muessen positiv sein.");
        }
        if (newNormal >= newWarning) {
            throw new BadRequestException("warningWaterLevel muss groesser als normalWaterLevel sein.");
        }
        if (newCritical <= newWarning) {
            throw new BadRequestException("criticalWaterLevel muss groesser als warningWaterLevel sein.");
        }

        if (patch.getName() != null && !patch.getName().isBlank()) {
            station.setName(patch.getName().trim());
        }
        if (patch.getRiver() != null && !patch.getRiver().isBlank()) {
            station.setRiver(patch.getRiver().trim());
        }
        if (patch.getLocation() != null) {
            station.setLocation(patch.getLocation());
        }
        station.setNormalWaterLevel(newNormal);
        station.setWarningWaterLevel(newWarning);
        station.setCriticalWaterLevel(newCritical);
        if (patch.getIsActive() != null) {
            station.setActive(patch.getIsActive());
        }
        return station;
    }

    private Measurement generateMeasurement(Station s, Measurement last) {
        Measurement m = new Measurement();
        m.setId(UUID.randomUUID().toString());
        m.setStationId(s.getId());
        m.setTimestamp(LocalDateTime.now());

        double rainfall = (last != null)
                ? Math.max(0, last.getRainfall() + random.nextGaussian() * 2.0)
                : Math.max(0, random.nextDouble() * 10.0);
        rainfall = Math.min(rainfall, 50.0);
        m.setRainfall(Math.round(rainfall * 10.0) / 10.0);

        double lastWaterLevel = (last != null) ? last.getWaterLevel() : s.getNormalWaterLevel();
        double waterLevel = Math.max(0, lastWaterLevel + (m.getRainfall() * 0.5) + (random.nextGaussian() * 2.0));
        m.setWaterLevel(Math.round(waterLevel * 100.0) / 100.0);

        double flowRate = m.getWaterLevel() * (2.0 + random.nextDouble() * 1.5);
        m.setFlowRate(Math.round(flowRate * 10.0) / 10.0);

        double lastTemp = (last != null) ? last.getTemperature() : 15.0;
        double temperature = Math.max(-20.0, Math.min(45.0, lastTemp + random.nextGaussian() * 0.3));
        m.setTemperature(Math.round(temperature * 10.0) / 10.0);

        int lastBattery = (last != null) ? last.getBatteryLevel() : 100;
        int batteryLevel = Math.max(0, Math.min(100, lastBattery - random.nextInt(2)));
        m.setBatteryLevel(batteryLevel);

        m.setStatus(batteryLevel < 10 ? StationStatus.MAINTENANCE : StationStatus.ONLINE);
        m.setWarningLevel(warningLevelCalculator.calculate(s, m.getWaterLevel()));
        return m;
    }
}
