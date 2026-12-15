package com.example.floodmonitor.service;

import com.example.floodmonitor.central.CentralPollingService;
import com.example.floodmonitor.central.CentralProperties;
import com.example.floodmonitor.exception.BadRequestException;
import com.example.floodmonitor.exception.ConflictException;
import com.example.floodmonitor.exception.ForbiddenException;
import com.example.floodmonitor.exception.ResourceNotFoundException;
import com.example.floodmonitor.model.*;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.security.AuditLogService;
import com.example.floodmonitor.security.SecurityContextHelper;
import com.example.floodmonitor.util.RequestUtils;
import org.springframework.stereotype.Service;

import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Service
public class StationService {

    private final StationRepository stationRepository;
    private final MeasurementRepository measurementRepository;
    private final CentralPollingService centralPollingService;
    private final CentralProperties centralProperties;
    private final AuditLogService auditLogService;

    public StationService(StationRepository stationRepository,
                          MeasurementRepository measurementRepository,
                          CentralPollingService centralPollingService,
                          CentralProperties centralProperties,
                          AuditLogService auditLogService) {
        this.stationRepository = stationRepository;
        this.measurementRepository = measurementRepository;
        this.centralPollingService = centralPollingService;
        this.centralProperties = centralProperties;
        this.auditLogService = auditLogService;
    }

    /**
     * Alle Stationen mit Filterung, Sortierung, Paginierung und rollenabhaengiger Sichtbarkeit.
     * VIEWER: sieht ausschliesslich aktive Stationen ohne interne Betriebsdaten.
     * ADMIN: sieht alle Stationen inkl. inaktiver Stationen und Polling-Metadaten.
     */
    public StationList getStations(String river,
                                   Boolean isActive,
                                   WarningLevel warningLevel,
                                   Integer pageParam,
                                   Integer sizeParam,
                                   Integer limitParam,
                                   String sortParam) {
        boolean isAdmin = SecurityContextHelper.isAdmin();
        int page = RequestUtils.resolvePage(pageParam);
        int size = RequestUtils.resolveSize(sizeParam, limitParam);
        SortDirection sort = RequestUtils.parseSortDirection(sortParam, SortDirection.ASC);

        List<Station> result = stationRepository.findAll();

        if (!isAdmin) {
            // VIEWER duerfen nur aktive Stationen einsehen
            if (Boolean.FALSE.equals(isActive)) {
                throw new ForbiddenException("Rolle VIEWER darf inaktive Stationen nicht abfragen.");
            }
            result = result.stream()
                    .filter(Station::isActive)
                    .collect(Collectors.toList());
        } else if (isActive != null) {
            result = result.stream()
                    .filter(s -> s.isActive() == isActive)
                    .collect(Collectors.toList());
        }

        if (river != null && !river.isBlank()) {
            result = result.stream()
                    .filter(s -> s.getRiver() != null && s.getRiver().equalsIgnoreCase(river.trim()))
                    .collect(Collectors.toList());
        }

        if (warningLevel != null) {
            result = result.stream()
                    .filter(s -> {
                        Optional<Measurement> latest = measurementRepository.findLatestByStationId(s.getId());
                        if (latest.isEmpty()) {
                            return warningLevel == WarningLevel.UNKNOWN;
                        }
                        return latest.get().getWarningLevel() == warningLevel;
                    })
                    .collect(Collectors.toList());
        }

        Comparator<Station> comparator = Comparator.comparing(Station::getId);
        if (sort == SortDirection.DESC) {
            comparator = comparator.reversed();
        }
        result.sort(comparator);

        long total = result.size();
        List<Station> pageSlice = RequestUtils.slicePage(result, page, size).stream()
                .map(s -> isAdmin ? s : s.copyForViewer())
                .collect(Collectors.toList());

        PaginationMetadata meta = PaginationMetadata.of(page, size, total, sort.toLower());
        return new StationList(pageSlice, meta);
    }

    public Station getStationById(String stationId) {
        Station station = stationRepository.findById(stationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Station " + stationId + " wurde nicht gefunden"));

        if (!SecurityContextHelper.isAdmin()) {
            if (!station.isActive()) {
                throw new ForbiddenException(
                        "Zugriff auf inaktive Station " + stationId + " erfordert die Rolle ADMIN.");
            }
            return station.copyForViewer();
        }
        return station;
    }

    public Station createStation(Station station) {
        validateNewStation(station);
        if (stationRepository.existsById(station.getId())) {
            throw new ConflictException("Station mit ID " + station.getId() + " existiert bereits.");
        }

        if (station.getStationUrl() != null && !station.getStationUrl().isBlank()) {
            station.setStationUrl(RequestUtils.validateStationUrl(
                    station.getStationUrl(), centralProperties.getAllowedHostsSet()));
        } else {
            station.setStationUrl(null);
        }

        stationRepository.save(station);
        auditLogService.record("CREATE_STATION", "/api/v1/stations/" + station.getId(),
                "Station '" + station.getName() + "' (" + station.getRiver() + ") angelegt");
        return station;
    }

    public Station patchStation(String stationId, StationPatchRequest patch) {
        if (patch == null) {
            throw new BadRequestException("Request-Body darf nicht leer sein.");
        }
        Station existing = stationRepository.findById(stationId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Station " + stationId + " wurde nicht gefunden"));

        double newNormal = patch.getNormalWaterLevel() != null ? patch.getNormalWaterLevel() : existing.getNormalWaterLevel();
        double newWarning = patch.getWarningWaterLevel() != null ? patch.getWarningWaterLevel() : existing.getWarningWaterLevel();
        double newCritical = patch.getCriticalWaterLevel() != null ? patch.getCriticalWaterLevel() : existing.getCriticalWaterLevel();
        validateWaterLevels(newNormal, newWarning, newCritical);

        if (patch.getLocation() != null) {
            validateLocation(patch.getLocation());
            existing.setLocation(patch.getLocation());
        }
        if (patch.getName() != null) {
            if (patch.getName().isBlank()) {
                throw new BadRequestException("Stationsname darf nicht leer sein.");
            }
            existing.setName(patch.getName().trim());
        }
        if (patch.getRiver() != null) {
            if (patch.getRiver().isBlank()) {
                throw new BadRequestException("Flussname darf nicht leer sein.");
            }
            existing.setRiver(patch.getRiver().trim());
        }
        if (patch.getStationUrl() != null) {
            if (patch.getStationUrl().isBlank()) {
                existing.setStationUrl(null);
            } else {
                existing.setStationUrl(RequestUtils.validateStationUrl(
                        patch.getStationUrl(), centralProperties.getAllowedHostsSet()));
            }
        }

        existing.setNormalWaterLevel(newNormal);
        existing.setWarningWaterLevel(newWarning);
        existing.setCriticalWaterLevel(newCritical);

        if (patch.getIsActive() != null) {
            existing.setActive(patch.getIsActive());
        }

        stationRepository.save(existing);

        // Falls die Station als eigener Prozess angebunden ist, Konfiguration synchronisieren
        centralPollingService.pushConfigToStation(existing, patch);

        auditLogService.record("UPDATE_STATION", "/api/v1/stations/" + stationId,
                "active=" + existing.isActive()
                        + ", warning=" + existing.getWarningWaterLevel()
                        + ", critical=" + existing.getCriticalWaterLevel());
        return existing;
    }

    public void deleteStation(String stationId) {
        if (!stationRepository.existsById(stationId)) {
            throw new ResourceNotFoundException("Station " + stationId + " wurde nicht gefunden");
        }
        stationRepository.deleteById(stationId);
        measurementRepository.deleteByStationId(stationId);
        auditLogService.record("DELETE_STATION", "/api/v1/stations/" + stationId,
                "Station und zugehoerige Messwerte geloescht");
    }

    public boolean exists(String stationId) {
        return stationRepository.findById(stationId).isPresent();
    }

    private void validateNewStation(Station station) {
        if (station == null) {
            throw new BadRequestException("Stationsdaten duerfen nicht leer sein.");
        }
        if (station.getId() == null || !station.getId().matches("^[A-Za-z0-9_-]{2,32}$")) {
            throw new BadRequestException("Ungueltige Stations-ID. Erlaubt: 2-32 Zeichen (Buchstaben, Ziffern, -, _).");
        }
        if (station.getName() == null || station.getName().isBlank()) {
            throw new BadRequestException("Stationsname darf nicht leer sein.");
        }
        if (station.getRiver() == null || station.getRiver().isBlank()) {
            throw new BadRequestException("Flussname darf nicht leer sein.");
        }
        validateLocation(station.getLocation());
        validateWaterLevels(station.getNormalWaterLevel(), station.getWarningWaterLevel(), station.getCriticalWaterLevel());
    }

    private void validateLocation(Location loc) {
        if (loc == null) {
            throw new BadRequestException("Standort (location) darf nicht fehlen.");
        }
        if (loc.getLatitude() < -90.0 || loc.getLatitude() > 90.0) {
            throw new BadRequestException("Breitengrad (latitude) muss zwischen -90 und 90 liegen.");
        }
        if (loc.getLongitude() < -180.0 || loc.getLongitude() > 180.0) {
            throw new BadRequestException("Laengengrad (longitude) muss zwischen -180 und 180 liegen.");
        }
    }

    private void validateWaterLevels(double normal, double warning, double critical) {
        if (normal < 0 || warning <= 0 || critical <= 0) {
            throw new BadRequestException("Wasserstand-Schwellwerte muessen nicht-negativ bzw. groesser 0 sein.");
        }
        if (normal >= warning) {
            throw new BadRequestException("warningWaterLevel muss groesser als normalWaterLevel sein.");
        }
        if (critical <= warning) {
            throw new BadRequestException("criticalWaterLevel muss groesser als warningWaterLevel sein.");
        }
    }
}