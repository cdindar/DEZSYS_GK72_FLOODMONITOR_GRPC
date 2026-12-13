package com.example.floodmonitor.controller;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.Statistics;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.service.StationService;
import com.example.floodmonitor.exception.ApiError;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Content;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.responses.ApiResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;

/**
 * Nimmt nur HTTP-Anfragen entgegen und gibt sie an den StationService weiter.
 * produces: JSON (Standard, steht an erster Stelle) und XML - gewaehlt ueber den Accept-Header.
 */
@RestController
@RequestMapping(value = "/api/v1/stations",
        produces = {MediaType.APPLICATION_JSON_VALUE, MediaType.APPLICATION_XML_VALUE})
@Tag(name = "Stationen", description = "Messstationen, Messwerte und Statistik")
public class StationController {

    private final StationService stationService;

    public StationController(StationService stationService) {
        this.stationService = stationService;
    }

    @GetMapping
    @Operation(summary = "Alle Messstationen abrufen (optional gefiltert)")
    @ApiResponse(responseCode = "200", description = "Liste der Stationen")
    @ApiResponse(responseCode = "400", description = "Ungueltiger Filterwert",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "406", description = "Format nicht unterstuetzt",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<Station> getStations(
            @Parameter(description = "Fluss, z.B. Donau") @RequestParam(required = false) String river,
            @Parameter(description = "nur aktive / inaktive Stationen") @RequestParam(required = false) Boolean isActive,
            @Parameter(description = "aktuelle Warnstufe") @RequestParam(required = false) WarningLevel warningLevel) {
        return stationService.getStations(river, isActive, warningLevel);
    }

    @GetMapping("/{stationId}")
    @Operation(summary = "Einzelne Station abrufen")
    @ApiResponse(responseCode = "200", description = "Die Station")
    @ApiResponse(responseCode = "404", description = "Station nicht gefunden",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "406", description = "Format nicht unterstuetzt",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public Station getStation(@Parameter(example = "ST-001") @PathVariable String stationId) {
        return stationService.getStation(stationId);
    }

    @GetMapping("/{stationId}/measurements/latest")
    @Operation(summary = "Aktuellsten Messwert einer Station abrufen")
    @ApiResponse(responseCode = "200", description = "Neueste Messung")
    @ApiResponse(responseCode = "404", description = "Station nicht gefunden oder noch keine Messung",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "406", description = "Format nicht unterstuetzt",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public Measurement getLatestMeasurement(@Parameter(example = "ST-001") @PathVariable String stationId) {
        return stationService.getLatestMeasurement(stationId);
    }

    @GetMapping("/{stationId}/measurements")
    @Operation(summary = "Historische Messwerte abrufen (neueste zuerst)")
    @ApiResponse(responseCode = "200", description = "Liste der Messungen")
    @ApiResponse(responseCode = "400", description = "Ungueltiger Zeitraum, Datum, Limit oder Warnstufe",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Station nicht gefunden",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "406", description = "Format nicht unterstuetzt",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public List<Measurement> getMeasurements(
            @Parameter(example = "ST-001") @PathVariable String stationId,
            @Parameter(description = "Beginn (ISO-8601), z.B. 2026-05-01T08:00:00Z") @RequestParam(required = false) Instant from,
            @Parameter(description = "Ende (ISO-8601), z.B. 2026-05-01T12:00:00Z") @RequestParam(required = false) Instant to,
            @Parameter(description = "maximale Anzahl (1-1000)") @RequestParam(defaultValue = "100") int limit,
            @Parameter(description = "nur Messungen mit dieser Warnstufe") @RequestParam(required = false) WarningLevel warningLevel) {
        return stationService.getMeasurements(stationId, from, to, limit, warningLevel);
    }

    @GetMapping("/{stationId}/statistics")
    @Operation(summary = "Statistik ueber die Messwerte einer Station")
    @ApiResponse(responseCode = "200", description = "Statistik")
    @ApiResponse(responseCode = "400", description = "Ungueltiger Zeitraum oder Datum",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "404", description = "Station nicht gefunden",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    @ApiResponse(responseCode = "406", description = "Format nicht unterstuetzt",
            content = @Content(schema = @Schema(implementation = ApiError.class)))
    public Statistics getStatistics(
            @Parameter(example = "ST-001") @PathVariable String stationId,
            @RequestParam(required = false) Instant from,
            @RequestParam(required = false) Instant to) {
        return stationService.getStatistics(stationId, from, to);
    }
}
