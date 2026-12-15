package com.example.floodmonitor.service;

import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.exception.ForbiddenException;
import com.example.floodmonitor.exception.ResourceNotFoundException;
import com.example.floodmonitor.model.*;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.security.SecurityContextHelper;
import com.example.floodmonitor.util.RequestUtils;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class MeasurementService {

    private final MeasurementRepository measurementRepository;
    private final StationRepository stationRepository;

    public MeasurementService(MeasurementRepository measurementRepository, StationRepository stationRepository) {
        this.measurementRepository = measurementRepository;
        this.stationRepository = stationRepository;
    }

    /**
     * Aktuellster Messwert einer Station.
     */
    public Measurement getLatestMeasurement(String stationId) {
        validateStationAccessible(stationId);
        return measurementRepository.findLatestByStationId(stationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Keine Messung für Station " + stationId + " vorhanden"));
    }

    /**
     * Historische Messwerte mit Filterung, chronologischer Sortierung (asc/desc) und seitenbasierter Paginierung.
     */
    public MeasurementList getMeasurements(String stationId,
                                           String fromStr,
                                           String toStr,
                                           Integer pageParam,
                                           Integer sizeParam,
                                           Integer limitParam,
                                           String sortParam,
                                           String warningLevelStr) {
        validateStationAccessible(stationId);

        LocalDateTime from = parseDateTime(fromStr, "from");
        LocalDateTime to = parseDateTime(toStr, "to");

        if (from != null && to != null && from.isAfter(to)) {
            throw new BadRequestException(
                    "Ungültiger Zeitraum: 'from' (" + fromStr + ") liegt nach 'to' (" + toStr + ")");
        }

        int page = RequestUtils.resolvePage(pageParam);
        int size = RequestUtils.resolveSize(sizeParam, limitParam);
        SortDirection sort = RequestUtils.parseSortDirection(sortParam, SortDirection.DESC);
        WarningLevel warningLevel = RequestUtils.parseWarningLevel(warningLevelStr);

        List<Measurement> filtered = measurementRepository.findByStationIdFilteredSorted(
                stationId, from, to, warningLevel, sort);

        long total = filtered.size();
        List<Measurement> slice = RequestUtils.slicePage(filtered, page, size);
        PaginationMetadata pagination = PaginationMetadata.of(page, size, total, sort.toLower());

        return new MeasurementList(slice, pagination);
    }

    /**
     * Alle aktuellen Warnungen (optional gefiltert nach warningLevel und river) inkl. Sortierung und Paginierung.
     */
    public MeasurementList getAlerts(WarningLevel warningLevel,
                                     String river,
                                     Integer pageParam,
                                     Integer sizeParam,
                                     Integer limitParam,
                                     String sortParam) {
        boolean isAdmin = SecurityContextHelper.isAdmin();
        int page = RequestUtils.resolvePage(pageParam);
        int size = RequestUtils.resolveSize(sizeParam, limitParam);
        SortDirection sort = RequestUtils.parseSortDirection(sortParam, SortDirection.DESC);

        List<Measurement> alerts;
        if (warningLevel != null) {
            alerts = measurementRepository.findByWarningLevel(warningLevel);
        } else {
            alerts = measurementRepository.findAll().stream()
                    .filter(m -> m.getWarningLevel() == WarningLevel.WARNING
                            || m.getWarningLevel() == WarningLevel.CRITICAL)
                    .collect(Collectors.toList());
        }

        alerts = alerts.stream()
                .filter(m -> {
                    Optional<Station> stationOpt = stationRepository.findById(m.getStationId());
                    if (stationOpt.isEmpty()) {
                        return false;
                    }
                    Station station = stationOpt.get();
                    if (!isAdmin && !station.isActive()) {
                        return false;
                    }
                    return river == null || river.isBlank()
                            || station.getRiver().equalsIgnoreCase(river.trim());
                })
                .collect(Collectors.toList());

        Comparator<Measurement> comparator = Comparator
                .comparing(Measurement::getTimestamp, Comparator.nullsLast(Comparator.naturalOrder()))
                .thenComparing(Measurement::getId, Comparator.nullsLast(Comparator.naturalOrder()));
        if (sort == SortDirection.DESC) {
            comparator = comparator.reversed();
        }
        alerts.sort(comparator);

        long total = alerts.size();
        List<Measurement> slice = RequestUtils.slicePage(alerts, page, size);
        PaginationMetadata pagination = PaginationMetadata.of(page, size, total, sort.toLower());

        return new MeasurementList(slice, pagination);
    }

    private void validateStationAccessible(String stationId) {
        Station station = stationRepository.findById(stationId)
                .orElseThrow(() -> new ResourceNotFoundException("Station " + stationId + " wurde nicht gefunden"));
        if (!SecurityContextHelper.isAdmin() && !station.isActive()) {
            throw new ForbiddenException(
                    "Zugriff auf Messwerte der inaktiven Station " + stationId + " erfordert die Rolle ADMIN.");
        }
    }

    private LocalDateTime parseDateTime(String value, String paramName) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return LocalDateTime.parse(value.trim());
        } catch (DateTimeParseException e) {
            throw new BadRequestException(
                    "Ungültiges Datumsformat für Parameter '" + paramName + "'. Erwartet: ISO-8601 (z.B. 2026-05-01T08:00:00)");
        }
    }
}