package com.example.floodmonitor.service;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.WarningLevel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;

/**
 * Berechnet die Warnstufe serverseitig (der Client kann sie nie vorgeben).
 *
 * Regeln:
 *   keine Messung oder ungueltiger Wert  -> UNKNOWN
 *   Wasserstand >= criticalWaterLevel    -> CRITICAL
 *   Wasserstand >= warningWaterLevel     -> WARNING
 *   sonst                                -> NORMAL
 *
 * Aktuelle Warnstufe einer Station: zusaetzlich UNKNOWN, wenn die neueste Messung
 * aelter als warning.max-measurement-age (Standard 60 s) ist.
 */
@Service
public class WarningLevelService {

    private final Clock clock;
    private final Duration maxMeasurementAge;

    public WarningLevelService(Clock clock,
                               @Value("${warning.max-measurement-age:PT60S}") Duration maxMeasurementAge) {
        this.clock = clock;
        this.maxMeasurementAge = maxMeasurementAge;
    }

    /** Warnstufe einer einzelnen Messung (wird in der Messung gespeichert). */
    public WarningLevel calculate(Station station, Measurement measurement) {
        if (measurement == null) {
            return WarningLevel.UNKNOWN;
        }
        double level = measurement.getWaterLevel();
        if (Double.isNaN(level) || level < 0) {
            return WarningLevel.UNKNOWN;
        }
        if (level >= station.getCriticalWaterLevel()) {
            return WarningLevel.CRITICAL;
        }
        if (level >= station.getWarningWaterLevel()) {
            return WarningLevel.WARNING;
        }
        return WarningLevel.NORMAL;
    }

    /** Aktuelle Warnstufe einer Station anhand ihrer neuesten Messung. */
    public WarningLevel effectiveLevel(Station station, Measurement latest) {
        if (latest == null || isOutdated(latest)) {
            return WarningLevel.UNKNOWN;
        }
        return calculate(station, latest);
    }

    /** Veraltet = aelter als maxMeasurementAge. */
    public boolean isOutdated(Measurement measurement) {
        Instant oldestValid = Instant.now(clock).minus(maxMeasurementAge);
        return measurement.getTimestamp().isBefore(oldestValid);
    }
}
