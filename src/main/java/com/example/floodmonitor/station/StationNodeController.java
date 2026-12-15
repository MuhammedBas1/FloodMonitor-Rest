package com.example.floodmonitor.station;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.MeasurementList;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationPatchRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/station")
@ConditionalOnProperty(name = "floodmonitor.mode", havingValue = "station")
@Tag(name = "Station Node (Internal)", description = "Interne Endpunkte eines einzelnen Messstations-Prozesses fuer das Polling durch die Zentrale")
public class StationNodeController {

    private final StationNodeService stationNodeService;

    public StationNodeController(StationNodeService stationNodeService) {
        this.stationNodeService = stationNodeService;
    }

    @GetMapping(value = "/info", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Metadaten dieser Messstation abrufen")
    public Station getInfo() {
        return stationNodeService.getStationInfo();
    }

    @GetMapping(value = "/measurements/latest", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Aktuellsten Messwert dieser Messstation abrufen")
    public Measurement getLatest() {
        return stationNodeService.getLatestMeasurement();
    }

    @GetMapping(value = "/measurements", produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Messwerte dieser Messstation abrufen (optional seit Zeitstempel 'since')")
    public MeasurementList getMeasurements(
            @RequestParam(required = false) String since,
            @RequestParam(required = false) Integer limit) {
        return new MeasurementList(stationNodeService.getMeasurements(since, limit));
    }

    @PatchMapping(value = "/config",
            consumes = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE},
            produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
    @Operation(summary = "Konfiguration (Schwellwerte / Aktivstatus) dieser Messstation aktualisieren")
    public Station patchConfig(@RequestBody StationPatchRequest patch) {
        return stationNodeService.updateConfig(patch);
    }
}
