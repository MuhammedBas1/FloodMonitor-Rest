package com.example.floodmonitor.repository;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.SortDirection;
import com.example.floodmonitor.model.WarningLevel;
import org.springframework.stereotype.Repository;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.stream.Collectors;

@Repository
public class MeasurementRepository {

    // stationId -> Liste von Measurements
    private final Map<String, List<Measurement>> measurements = new ConcurrentHashMap<>();
    // Deduplizierung von gepollten Messungen ueber Measurement-ID
    private final Set<String> seenIds = ConcurrentHashMap.newKeySet();

    public void save(Measurement measurement) {
        if (measurement.getId() != null) {
            seenIds.add(measurement.getId());
        }
        measurements.computeIfAbsent(measurement.getStationId(), k -> new CopyOnWriteArrayList<>())
                .add(measurement);
    }

    /**
     * Speichert eine Messung idempotent (verhindert Duplikate beim wiederholten Polling durch die Zentrale).
     */
    public boolean saveIfAbsent(Measurement measurement) {
        if (measurement == null || measurement.getStationId() == null) {
            return false;
        }
        if (measurement.getId() != null && !seenIds.add(measurement.getId())) {
            return false;
        }
        measurements.computeIfAbsent(measurement.getStationId(), k -> new CopyOnWriteArrayList<>())
                .add(measurement);
        return true;
    }

    public List<Measurement> findByStationId(String stationId) {
        return measurements.getOrDefault(stationId, new ArrayList<>());
    }

    public Optional<Measurement> findLatestByStationId(String stationId) {
        List<Measurement> list = measurements.get(stationId);
        if (list == null || list.isEmpty()) {
            return Optional.empty();
        }
        return list.stream()
                .max(Comparator.comparing(Measurement::getTimestamp,
                        Comparator.nullsFirst(Comparator.naturalOrder())));
    }

    public List<Measurement> findByStationIdFilteredSorted(String stationId,
                                                           LocalDateTime from,
                                                           LocalDateTime to,
                                                           WarningLevel warningLevel,
                                                           SortDirection sortDirection) {
        Comparator<Measurement> comparator = Comparator
                .comparing(Measurement::getTimestamp, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Measurement::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        if (sortDirection == SortDirection.DESC) {
            comparator = comparator.reversed();
        }

        return measurements.getOrDefault(stationId, Collections.emptyList())
                .stream()
                .filter(m -> from == null || (m.getTimestamp() != null && !m.getTimestamp().isBefore(from)))
                .filter(m -> to == null || (m.getTimestamp() != null && !m.getTimestamp().isAfter(to)))
                .filter(m -> warningLevel == null || m.getWarningLevel() == warningLevel)
                .sorted(comparator)
                .collect(Collectors.toList());
    }

    public List<Measurement> findAll() {
        return measurements.values().stream()
                .flatMap(List::stream)
                .collect(Collectors.toList());
    }

    public List<Measurement> findByWarningLevel(WarningLevel warningLevel) {
        return measurements.values().stream()
                .flatMap(List::stream)
                .filter(m -> m.getWarningLevel() == warningLevel)
                .collect(Collectors.toList());
    }

    public void deleteByStationId(String stationId) {
        List<Measurement> removed = measurements.remove(stationId);
        if (removed != null) {
            for (Measurement m : removed) {
                if (m.getId() != null) {
                    seenIds.remove(m.getId());
                }
            }
        }
    }

    public void clear() {
        measurements.clear();
        seenIds.clear();
    }
}