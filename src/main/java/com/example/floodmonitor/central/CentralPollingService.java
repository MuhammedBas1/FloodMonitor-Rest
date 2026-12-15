package com.example.floodmonitor.central;

import com.example.floodmonitor.model.*;
import com.example.floodmonitor.repository.MeasurementRepository;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.security.SecurityProperties;
import com.example.floodmonitor.security.StationTokenAuthFilter;
import com.example.floodmonitor.service.WarningLevelCalculator;
import com.example.floodmonitor.util.RequestUtils;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.LocalDateTime;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Zentrale-Service: Fragt in regelmaessigen Abstaenden alle konfigurierten Messstations-Prozesse per HTTP ab
 * und fuehrt die Werte aller Einzelstationen in einer gemeinsamen Datenstruktur (CentralOverview,
 * StationRepository & MeasurementRepository) zusammen.
 */
@Service
public class CentralPollingService {

    private static final Logger log = LoggerFactory.getLogger(CentralPollingService.class);

    private final CentralProperties centralProperties;
    private final SecurityProperties securityProperties;
    private final StationRepository stationRepository;
    private final MeasurementRepository measurementRepository;
    private final WarningLevelCalculator warningLevelCalculator;
    private final RestClient restClient;

    // Aggregierter Live-Zustand pro Messstations-URL (bzw. Stations-ID)
    private final Map<String, StationPollingState> pollingStates = new ConcurrentHashMap<>();

    @Value("${floodmonitor.mode:standalone}")
    private String mode;

    public CentralPollingService(CentralProperties centralProperties,
                                 SecurityProperties securityProperties,
                                 StationRepository stationRepository,
                                 MeasurementRepository measurementRepository,
                                 WarningLevelCalculator warningLevelCalculator,
                                 RestClient stationRestClient) {
        this.centralProperties = centralProperties;
        this.securityProperties = securityProperties;
        this.stationRepository = stationRepository;
        this.measurementRepository = measurementRepository;
        this.warningLevelCalculator = warningLevelCalculator;
        this.restClient = stationRestClient;
    }

    @Scheduled(fixedDelayString = "${central.polling.interval:5000}")
    public void scheduledPoll() {
        if (!centralProperties.getPolling().isEnabled()) {
            return;
        }
        pollAllStations();
    }

    /**
     * Fragt alle konfigurierten und dynamisch registrierten Messstations-Prozesse einmalig ab
     * und aktualisiert die gemeinsame Datenstruktur der Zentrale.
     */
    public CentralOverview pollAllStations() {
        Set<String> urlsToPoll = collectTargetUrls();
        for (String url : urlsToPoll) {
            pollSingleStation(url);
        }
        return buildOverview();
    }

    public void pollSingleStation(String rawUrl) {
        String baseUrl;
        try {
            baseUrl = RequestUtils.validateStationUrl(rawUrl, centralProperties.getAllowedHostsSet());
        } catch (Exception ex) {
            log.warn("Ueberspringe ungueltige Stations-URL '{}': {}", rawUrl, ex.getMessage());
            return;
        }
        if (baseUrl == null) {
            return;
        }

        StationPollingState state = pollingStates.computeIfAbsent(baseUrl, u -> {
            StationPollingState s = new StationPollingState();
            s.setStationUrl(u);
            s.setPollingStatus("PENDING");
            return s;
        });

        LocalDateTime now = LocalDateTime.now();
        state.setLastPolledAt(now);

        try {
            // 1. Stations-Metadaten abrufen
            Station remoteStation = fetchJson(baseUrl + "/station/info", Station.class);
            if (remoteStation == null || remoteStation.getId() == null) {
                throw new IllegalStateException("Stationsantwort enthaelt keine gueltige Stations-ID.");
            }

            // Lokale Schwellwert-/Status-Overrides uebernehmen oder remote uebernehmen
            remoteStation.setStationUrl(baseUrl);
            remoteStation.setPollingStatus("ONLINE");
            remoteStation.setLastPolledAt(now);
            stationRepository.save(remoteStation);

            // 2. Messwerte seit letztem Zeitstempel abrufen
            Optional<Measurement> latestStored = measurementRepository.findLatestByStationId(remoteStation.getId());
            String measurementsUrl = latestStored
                    .map(m -> baseUrl + "/station/measurements?since=" + m.getTimestamp())
                    .orElse(baseUrl + "/station/measurements?limit=50");

            MeasurementList remoteList = fetchJson(measurementsUrl, MeasurementList.class);
            int addedCount = 0;
            if (remoteList != null && remoteList.getMeasurements() != null) {
                for (Measurement m : remoteList.getMeasurements()) {
                    m.setStationId(remoteStation.getId());
                    // Warnstufe wird in der Zentrale autoritativ serverseitig berechnet
                    m.setWarningLevel(warningLevelCalculator.calculate(remoteStation, m.getWaterLevel()));
                    if (measurementRepository.saveIfAbsent(m)) {
                        addedCount++;
                    }
                }
            }

            // 3. Aggregierten Zustand aktualisieren
            state.setStationId(remoteStation.getId());
            state.setStationName(remoteStation.getName());
            state.setRiver(remoteStation.getRiver());
            state.setActive(remoteStation.isActive());
            state.setPollingStatus("ONLINE");
            state.setLastSuccessfulSyncAt(now);
            state.setConsecutiveFailures(0);
            state.setLastError(null);
            state.setTotalMeasurementsCollected(measurementRepository.findByStationId(remoteStation.getId()).size());
            state.setLatestMeasurement(measurementRepository.findLatestByStationId(remoteStation.getId()).orElse(null));

            if (addedCount > 0) {
                log.debug("Station {} ({}) synchronisiert: {} neue Messwerte.", remoteStation.getId(), baseUrl, addedCount);
            }
        } catch (Exception ex) {
            state.setPollingStatus("OFFLINE");
            state.setConsecutiveFailures(state.getConsecutiveFailures() + 1);
            state.setLastError(ex.getClass().getSimpleName() + ": " + ex.getMessage());

            if (state.getStationId() != null) {
                stationRepository.findById(state.getStationId()).ifPresent(existing -> {
                    existing.setPollingStatus("OFFLINE");
                    existing.setLastPolledAt(now);
                    stationRepository.save(existing);
                });
            }
            log.warn("Messstation unter {} nicht erreichbar: {}", baseUrl, ex.getMessage());
        }
    }

    /**
     * Propagiert eine administrative Konfigurationsaenderung (PATCH) an den zugehoerigen Stations-Prozess.
     */
    public boolean pushConfigToStation(Station station, StationPatchRequest patch) {
        if (station == null || station.getStationUrl() == null || station.getStationUrl().isBlank()) {
            return false;
        }
        String baseUrl = RequestUtils.validateStationUrl(station.getStationUrl(), centralProperties.getAllowedHostsSet());
        if (baseUrl == null) {
            return false;
        }
        try {
            RestClient.RequestBodySpec req = restClient.patch()
                    .uri(baseUrl + "/station/config")
                    .contentType(MediaType.APPLICATION_JSON)
                    .accept(MediaType.APPLICATION_JSON);
            applyStationToken(req);
            req.body(patch).retrieve().toBodilessEntity();
            return true;
        } catch (Exception ex) {
            log.warn("Konfigurations-Sync an Station {} ({}) fehlgeschlagen: {}", station.getId(), baseUrl, ex.getMessage());
            return false;
        }
    }

    /**
     * Erzeugt die vollstaendige, aggregierte Gesamtsicht ueber alle Stationen (Polling-Prozesse + lokale Stationen).
     */
    public CentralOverview buildOverview() {
        Map<String, StationPollingState> merged = new LinkedHashMap<>();

        // Alle bekannten Stationen aus dem Repository einbeziehen
        for (Station s : stationRepository.findAll()) {
            StationPollingState snapshot = null;
            if (s.getStationUrl() != null && pollingStates.containsKey(s.getStationUrl())) {
                snapshot = pollingStates.get(s.getStationUrl());
            }
            if (snapshot == null) {
                snapshot = new StationPollingState();
                snapshot.setStationId(s.getId());
                snapshot.setStationName(s.getName());
                snapshot.setRiver(s.getRiver());
                snapshot.setStationUrl(s.getStationUrl());
                snapshot.setActive(s.isActive());
                snapshot.setPollingStatus(s.getPollingStatus() != null
                        ? s.getPollingStatus()
                        : (s.isActive() ? "LOCAL_ONLINE" : "INACTIVE"));
                snapshot.setLastPolledAt(s.getLastPolledAt());
            }
            snapshot.setTotalMeasurementsCollected(measurementRepository.findByStationId(s.getId()).size());
            snapshot.setLatestMeasurement(measurementRepository.findLatestByStationId(s.getId()).orElse(null));
            merged.put(s.getId(), snapshot);
        }

        // Auch noch nicht erreichbare konfigurierte URLs ausweisen
        for (Map.Entry<String, StationPollingState> entry : pollingStates.entrySet()) {
            StationPollingState state = entry.getValue();
            String key = state.getStationId() != null ? state.getStationId() : entry.getKey();
            merged.putIfAbsent(key, state);
        }

        List<StationPollingState> list = new ArrayList<>(merged.values());
        list.sort(Comparator.comparing(s -> s.getStationId() != null ? s.getStationId() : s.getStationUrl()));

        int online = 0;
        int offline = 0;
        long warning = 0;
        long critical = 0;

        for (StationPollingState s : list) {
            if ("ONLINE".equalsIgnoreCase(s.getPollingStatus()) || "LOCAL_ONLINE".equalsIgnoreCase(s.getPollingStatus())) {
                online++;
            } else {
                offline++;
            }
            if (s.getLatestMeasurement() != null) {
                WarningLevel wl = s.getLatestMeasurement().getWarningLevel();
                if (wl == WarningLevel.WARNING) {
                    warning++;
                } else if (wl == WarningLevel.CRITICAL) {
                    critical++;
                }
            }
        }

        return new CentralOverview(
                LocalDateTime.now(),
                mode,
                list.size(),
                online,
                offline,
                warning,
                critical,
                list
        );
    }

    public void clearStates() {
        pollingStates.clear();
    }

    private Set<String> collectTargetUrls() {
        Set<String> urls = new LinkedHashSet<>();
        if (centralProperties.getStations() != null) {
            for (String u : centralProperties.getStations()) {
                if (u != null && !u.isBlank()) {
                    urls.add(u.trim());
                }
            }
        }
        for (Station s : stationRepository.findAll()) {
            if (s.getStationUrl() != null && !s.getStationUrl().isBlank()) {
                urls.add(s.getStationUrl().trim());
            }
        }
        return urls;
    }

    private <T> T fetchJson(String url, Class<T> responseType) {
        RestClient.RequestHeadersSpec<?> req = restClient.get()
                .uri(url)
                .accept(MediaType.APPLICATION_JSON);
        applyStationToken(req);
        return req.retrieve().body(responseType);
    }

    private void applyStationToken(RestClient.RequestHeadersSpec<?> req) {
        String token = securityProperties.getStationToken();
        if (token != null && !token.isBlank()) {
            req.header(StationTokenAuthFilter.STATION_TOKEN_HEADER, token);
        }
    }
}
