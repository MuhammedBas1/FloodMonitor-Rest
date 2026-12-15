package com.example.floodmonitor.controller;

import com.example.floodmonitor.model.MeasurementList;
import com.example.floodmonitor.service.MeasurementService;
import com.example.floodmonitor.util.RequestUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/alerts")
@Tag(name = "Alerts", description = "Aktuelle Warnmeldungen mit Paginierung und Sortierung")
public class AlertController {

    private final MeasurementService measurementService;

    public AlertController(MeasurementService measurementService) {
        this.measurementService = measurementService;
    }

    @GetMapping(produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Aktuelle Warnungen paginiert abrufen",
            description = "Ohne Filter: alle Messungen mit WARNING oder CRITICAL. Optionale Filter: warningLevel, river. Paginierung: page, size (Alias: limit), sort (asc|desc).",
            responses = {
                    @ApiResponse(responseCode = "200", description = "Paginierte Liste der Warnungen"),
                    @ApiResponse(responseCode = "400", description = "Ungültige Warnstufe oder Paginierungsparameter"),
                    @ApiResponse(responseCode = "401", description = "Nicht authentifiziert"),
                    @ApiResponse(responseCode = "406", description = "Accept-Header nicht unterstützt")
            })
    public MeasurementList getAlerts(
            @Parameter(description = "Filter nach Warnstufe")
            @RequestParam(required = false) String warningLevel,
            @Parameter(description = "Filter nach Fluss")
            @RequestParam(required = false) String river,
            @Parameter(description = "Seitennummer (0-basiert, Default: 0)")
            @RequestParam(required = false) Integer page,
            @Parameter(description = "Eintraege pro Seite (1-1000, Default: 20)")
            @RequestParam(required = false) Integer size,
            @Parameter(description = "Alias fuer size (1-1000)")
            @RequestParam(required = false) Integer limit,
            @Parameter(description = "Chronologische Sortierrichtung (asc | desc, Default: desc)")
            @RequestParam(required = false) String sort) {

        return measurementService.getAlerts(
                RequestUtils.parseWarningLevel(warningLevel), river, page, size, limit, sort);
    }
}