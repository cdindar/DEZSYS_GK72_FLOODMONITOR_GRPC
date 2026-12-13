package com.example.floodmonitor;

import com.example.floodmonitor.model.Location;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.service.WarningLevelService;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** Prueft die Warnstufen-Regeln (Warnwert 400 cm, kritisch 550 cm, max. Alter 60 s). */
class WarningLevelServiceTest {

    private static final Instant NOW = Instant.parse("2026-05-01T12:00:00Z");

    private final WarningLevelService service =
            new WarningLevelService(Clock.fixed(NOW, ZoneOffset.UTC), Duration.ofSeconds(60));
    private final Station station = new Station("ST-T", "Test", "Donau", new Location(0, 0),
            250, 400, 550, true, StationStatus.ONLINE);

    private Measurement withLevel(double waterLevel) {
        Measurement m = new Measurement();
        m.setWaterLevel(waterLevel);
        m.setTimestamp(NOW);
        return m;
    }

    @Test
    void normal() {
        assertEquals(WarningLevel.NORMAL, service.calculate(station, withLevel(399.9)));
    }

    @Test
    void warning() {
        assertEquals(WarningLevel.WARNING, service.calculate(station, withLevel(400)));
        assertEquals(WarningLevel.WARNING, service.calculate(station, withLevel(549.9)));
    }

    @Test
    void critical() {
        assertEquals(WarningLevel.CRITICAL, service.calculate(station, withLevel(550)));
    }

    @Test
    void unknownWithoutMeasurement() {
        assertEquals(WarningLevel.UNKNOWN, service.effectiveLevel(station, null));
    }

    @Test
    void unknownWhenOutdated() {
        Measurement m = withLevel(600);
        m.setTimestamp(NOW.minusSeconds(61));
        assertEquals(WarningLevel.UNKNOWN, service.effectiveLevel(station, m));
    }
}
