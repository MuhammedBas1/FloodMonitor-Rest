package com.example.floodmonitor.central;

import com.example.floodmonitor.security.AuditLogService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/central")
@Tag(name = "Central Aggregator (Admin)", description = "Aggregierte Gesamtsicht und Polling-Steuerung der Zentrale (nur ADMIN)")
public class CentralController {

    private final CentralPollingService centralPollingService;
    private final AuditLogService auditLogService;

    public CentralController(CentralPollingService centralPollingService, AuditLogService auditLogService) {
        this.centralPollingService = centralPollingService;
        this.auditLogService = auditLogService;
    }

    @GetMapping(value = "/overview", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Aggregierte Zentrale-Uebersicht aller Messstationen abrufen (nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Aggregierte Datenstruktur aller Stationen"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt")
            })
    public CentralOverview getOverview() {
        return centralPollingService.buildOverview();
    }

    @PostMapping(value = "/poll", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Sofortige Abfrage aller Messstations-Prozesse ausloesen (nur ADMIN)",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Polling abgeschlossen, aktuelle Uebersicht"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "403", description = "Nur fuer Rolle ADMIN erlaubt")
            })
    public CentralOverview triggerPoll() {
        auditLogService.record("MANUAL_POLL", "/api/v1/central/poll", "Manuelles Polling aller Stationen gestartet");
        return centralPollingService.pollAllStations();
    }
}
