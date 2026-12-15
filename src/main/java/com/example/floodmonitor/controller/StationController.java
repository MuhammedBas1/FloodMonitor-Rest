package com.example.floodmonitor.controller;

import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationList;
import com.example.floodmonitor.model.StationPatchRequest;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.service.StationService;
import com.example.floodmonitor.util.RequestUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;

@RestController
@RequestMapping("/api/v1/stations")
@Tag(name = "Stations", description = "Abruf, Filterung, Paginierung und Administration der Messstationen")
public class StationController {

    private final StationService stationService;

    public StationController(StationService stationService) {
        this.stationService = stationService;
    }

    @GetMapping(produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Alle Messstationen paginiert abrufen",
            description = "VIEWER sieht nur aktive Stationen ohne interne Betriebsdaten. ADMIN sieht alle Stationen inkl. inaktiver Stationen und Polling-Status.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Paginierte Liste der Stationen (JSON oder XML)"),
                    @ApiResponse(responseCode = "400", description = "Ungültiger Filter- oder Paginierungsparameter"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Keine Berechtigung fuer angeforderte Filter"),
                    @ApiResponse(responseCode = "406", description = "Accept-Header nicht unterstützt")
            })
    public StationList getStations(
            @Parameter(description = "Filter nach Fluss, z. B. Donau")
            @RequestParam(required = false) String river,
            @Parameter(description = "Filter nach Aktivstatus (true/false; false nur fuer ADMIN)")
            @RequestParam(required = false) Boolean isActive,
            @Parameter(description = "Filter nach aktueller Warnstufe (NORMAL, WARNING, CRITICAL, UNKNOWN)")
            @RequestParam(required = false) String warningLevel,
            @Parameter(description = "Seitennummer (0-basiert, Default: 0)")
            @RequestParam(required = false) Integer page,
            @Parameter(description = "Eintraege pro Seite (1-1000, Default: 20)")
            @RequestParam(required = false) Integer size,
            @Parameter(description = "Alias fuer size (Abwaertskompatibilitaet, 1-1000)")
            @RequestParam(required = false) Integer limit,
            @Parameter(description = "Sortierrichtung nach Stations-ID (asc | desc, Default: asc)")
            @RequestParam(required = false) String sort) {

        WarningLevel level = RequestUtils.parseWarningLevel(warningLevel);
        return stationService.getStations(river, isActive, level, page, size, limit, sort);
    }

    @GetMapping(value = "/{stationId}", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Einzelne Station abrufen",
            description = "VIEWER darf aktive Stationen lesen; Zugriff auf inaktive Stationen erfordert ADMIN.",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Station gefunden"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Inaktive Station nur fuer ADMIN"),
                    @ApiResponse(responseCode = "404", description = "Station nicht gefunden"),
                    @ApiResponse(responseCode = "406", description = "Accept-Header nicht unterstützt")
            })
    public Station getStation(@PathVariable String stationId) {
        return stationService.getStationById(stationId);
    }

    @PostMapping(
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Neue Messstation anlegen (nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "201", description = "Station erfolgreich angelegt"),
                    @ApiResponse(responseCode = "400", description = "Ungueltige Stationsdaten oder Schwellwerte"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt"),
                    @ApiResponse(responseCode = "409", description = "Station mit dieser ID existiert bereits")
            })
    public ResponseEntity<Station> createStation(@RequestBody Station station) {
        Station created = stationService.createStation(station);
        return ResponseEntity
                .created(URI.create("/api/v1/stations/" + created.getId()))
                .body(created);
    }

    @PatchMapping(value = "/{stationId}",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Messstation teilweise aktualisieren (Schwellwerte, Aktivstatus, Metadaten - nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Station erfolgreich aktualisiert"),
                    @ApiResponse(responseCode = "400", description = "Ungueltige Parameter (z. B. criticalWaterLevel <= warningWaterLevel)"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt"),
                    @ApiResponse(responseCode = "404", description = "Station nicht gefunden")
            })
    public Station patchStation(@PathVariable String stationId, @RequestBody StationPatchRequest patch) {
        return stationService.patchStation(stationId, patch);
    }

    @DeleteMapping("/{stationId}")
    @Operation(summary = "Messstation und zugehoerige Messwerte loeschen (nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "204", description = "Station erfolgreich geloescht"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt"),
                    @ApiResponse(responseCode = "404", description = "Station nicht gefunden")
            })
    public ResponseEntity<Void> deleteStation(@PathVariable String stationId) {
        stationService.deleteStation(stationId);
        return ResponseEntity.noContent().build();
    }
}