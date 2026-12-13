package com.example.floodmonitor.service;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.repository.StationRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.Random;

/**
 * Erzeugt regelmaessig neue Messwerte fuer jede aktive Station.
 * Jeder neue Wert baut auf dem vorherigen Wert auf (siehe createNextMeasurement).
 * Jede gespeicherte Messung wird an die gRPC-Abonnenten weitergegeben.
 */
@Service
public class SimulationService {

    private final StationRepository repository;
    private final WarningLevelService warningLevelService;
    private final MeasurementBroadcaster broadcaster;
    private final Clock clock;
    private final Random random = new Random();

    @Value("${simulation.enabled:true}")
    private boolean enabled;

    public SimulationService(StationRepository repository, WarningLevelService warningLevelService,
                             MeasurementBroadcaster broadcaster, Clock clock) {
        this.repository = repository;
        this.warningLevelService = warningLevelService;
        this.broadcaster = broadcaster;
        this.clock = clock;
    }

    /** Wird alle simulation.interval Millisekunden von Spring aufgerufen. */
    @Scheduled(fixedRateString = "${simulation.interval:10000}")
    public void simulate() {
        if (!enabled) {
            return;
        }
        for (Station station : repository.findAll()) {
            // deaktivierte oder ausgefallene Stationen liefern keine Messungen
            if (!station.getIsActive() || station.getStatus() == StationStatus.OFFLINE) {
                continue;
            }
            Measurement previous = repository.findLatestMeasurement(station.getId()).orElse(null);
            record(station, createNextMeasurement(station, previous));
        }
    }

    /** Speichert eine neue Messung und schickt sie danach an alle Abonnenten. */
    public void record(Station station, Measurement measurement) {
        repository.addMeasurement(measurement);
        station.setStatus(measurement.getStatus());
        station.setCurrentWarningLevel(measurement.getWarningLevel());
        broadcaster.publish(measurement);
    }

    public Measurement createNextMeasurement(Station station, Measurement previous) {
        double waterLevel;
        double rainfall;
        double temperature;
        int batteryLevel;
        StationStatus status;

        if (previous == null) {
            // erste Messung: Normalwasserstand, wenig Regen, voller Akku
            waterLevel = station.getNormalWaterLevel();
            rainfall = 2;
            temperature = 12;
            batteryLevel = 100;
            status = StationStatus.ONLINE;
        } else {
            // Regen: aendert sich langsam, selten ein Starkregen-Ereignis
            rainfall = previous.getRainfall() * 0.9 + between(-1, 2.5);
            if (random.nextDouble() < 0.03) {
                rainfall += 25;
            }
            rainfall = clamp(rainfall, 0, 80);

            // Wasserstand: Regen ueber 5 mm/h laesst ihn steigen, darunter sinkt er,
            // zusaetzlich zieht er langsam zurueck Richtung Normalwasserstand
            double change = (rainfall - 5) * 1.2
                    - (previous.getWaterLevel() - station.getNormalWaterLevel()) * 0.05
                    + between(-2, 2);
            waterLevel = Math.max(0, previous.getWaterLevel() + change);

            temperature = clamp(previous.getTemperature() + between(-0.5, 0.5), -20, 40);

            // Akku sinkt um 0 oder 1 Prozent pro Messung
            batteryLevel = Math.max(0, previous.getBatteryLevel() - random.nextInt(2));

            if (previous.getStatus() == StationStatus.MAINTENANCE) {
                batteryLevel = 100;              // bei der Wartung wurde der Akku getauscht
                status = StationStatus.ONLINE;
            } else if (batteryLevel < 10) {
                status = StationStatus.MAINTENANCE;
            } else {
                status = StationStatus.ONLINE;
            }
        }

        // hoeherer Wasserstand -> hoehere Durchflussmenge (+/- 2 % Schwankung)
        double flowRate = waterLevel * 2.5 * (1 + between(-0.02, 0.02));

        Measurement m = new Measurement();
        m.setStationId(station.getId());
        m.setTimestamp(Instant.now(clock).truncatedTo(ChronoUnit.SECONDS));
        m.setWaterLevel(round(waterLevel));
        m.setFlowRate(round(flowRate));
        m.setRainfall(round(rainfall));
        m.setTemperature(round(temperature));
        m.setBatteryLevel(batteryLevel);
        m.setStatus(status);
        m.setWarningLevel(warningLevelService.calculate(station, m));
        return m;
    }

    private double between(double min, double max) {
        return min + random.nextDouble() * (max - min);
    }

    private double clamp(double value, double min, double max) {
        return Math.max(min, Math.min(max, value));
    }

    private double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
