package com.example.floodmonitor.repository;

import com.example.floodmonitor.model.Location;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Speichert Stationen und Messungen im Arbeitsspeicher (keine Datenbank).
 * Die Methoden sind synchronized, weil der Simulator und die HTTP-Anfragen
 * gleichzeitig (in verschiedenen Threads) zugreifen.
 */
@Repository
public class StationRepository {

    private final List<Station> stations = new ArrayList<>();
    private final Map<String, List<Measurement>> measurements = new HashMap<>();

    public StationRepository() {
        // id, name, Fluss, Position, normal / Warnung / kritisch (cm), aktiv, Status
        addStation(new Station("ST-001", "Wien Reichsbruecke", "Donau", new Location(48.2295, 16.4110),
                250, 400, 550, true, StationStatus.ONLINE));
        addStation(new Station("ST-002", "Linz", "Donau", new Location(48.3069, 14.2858),
                300, 500, 650, true, StationStatus.ONLINE));
        addStation(new Station("ST-003", "Salzburg", "Salzach", new Location(47.8095, 13.0550),
                200, 350, 500, true, StationStatus.ONLINE));
        addStation(new Station("ST-004", "Innsbruck", "Inn", new Location(47.2692, 11.4041),
                220, 380, 520, false, StationStatus.OFFLINE));
    }

    private void addStation(Station station) {
        stations.add(station);
        measurements.put(station.getId(), new ArrayList<>());
    }

    public synchronized List<Station> findAll() {
        return new ArrayList<>(stations);
    }

    public synchronized Optional<Station> findById(String id) {
        return stations.stream().filter(s -> s.getId().equals(id)).findFirst();
    }

    /** Alle Messungen einer Station, aelteste zuerst. */
    public synchronized List<Measurement> findMeasurements(String stationId) {
        return new ArrayList<>(measurements.getOrDefault(stationId, List.of()));
    }

    /** Die neueste Messung einer Station (oder leer, wenn es noch keine gibt). */
    public synchronized Optional<Measurement> findLatestMeasurement(String stationId) {
        List<Measurement> list = measurements.getOrDefault(stationId, List.of());
        if (list.isEmpty()) {
            return Optional.empty();
        }
        return Optional.of(list.get(list.size() - 1));
    }

    public synchronized void addMeasurement(Measurement measurement) {
        List<Measurement> list = measurements.get(measurement.getStationId());
        list.add(measurement);
        // damit der Speicher nicht endlos waechst: nur die letzten 10000 Messungen behalten
        if (list.size() > 10000) {
            list.remove(0);
        }
    }

    /** Loescht alle Messungen (wird von den Tests verwendet). */
    public synchronized void clearMeasurements() {
        measurements.values().forEach(List::clear);
    }
}
