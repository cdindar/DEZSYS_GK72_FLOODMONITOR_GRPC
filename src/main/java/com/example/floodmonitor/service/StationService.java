package com.example.floodmonitor.service;

import com.example.floodmonitor.exception.InvalidRequestException;
import com.example.floodmonitor.exception.NotFoundException;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.Statistics;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.repository.StationRepository;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

@Service
public class StationService {

    public static final int DEFAULT_LIMIT = 100;
    public static final int MAX_LIMIT = 1000;

    private final StationRepository repository;
    private final WarningLevelService warningLevelService;

    public StationService(StationRepository repository, WarningLevelService warningLevelService) {
        this.repository = repository;
        this.warningLevelService = warningLevelService;
    }

    /**
     * Alle Stationen, optional gefiltert. Ein Filter mit null wird ignoriert.
     * Der Warnstufen-Filter verwendet die aktuelle Warnstufe (UNKNOWN, wenn veraltet).
     */
    public List<Station> getStations(String river, Boolean isActive, WarningLevel warningLevel) {
        List<Station> result = new ArrayList<>();
        for (Station s : repository.findAll()) {
            refreshWarningLevel(s);
            if (river != null && !s.getRiver().equalsIgnoreCase(river)) continue;
            if (isActive != null && s.getIsActive() != isActive) continue;
            if (warningLevel != null && s.getCurrentWarningLevel() != warningLevel) continue;
            result.add(s);
        }
        return result;
    }

    public Station getStation(String id) {
        if (id == null || id.isBlank()) {
            throw new InvalidRequestException("Station-ID fehlt");
        }
        Station station = repository.findById(id)
                .orElseThrow(() -> new NotFoundException("Station " + id + " wurde nicht gefunden"));
        refreshWarningLevel(station);
        return station;
    }

    /** Setzt currentWarningLevel auf die aktuelle Warnstufe (eine veraltete Messung ergibt UNKNOWN). */
    private void refreshWarningLevel(Station station) {
        Measurement latest = repository.findLatestMeasurement(station.getId()).orElse(null);
        station.setCurrentWarningLevel(warningLevelService.effectiveLevel(station, latest));
    }

    public Measurement getLatestMeasurement(String stationId) {
        getStation(stationId); // wirft 404, wenn es die Station nicht gibt
        return repository.findLatestMeasurement(stationId)
                .orElseThrow(() -> new NotFoundException("Fuer Station " + stationId + " gibt es noch keine Messung"));
    }

    /** Historische Messwerte, neueste zuerst, hoechstens 'limit' Stueck. */
    public List<Measurement> getMeasurements(String stationId, Instant from, Instant to,
                                             int limit, WarningLevel warningLevel) {
        getStation(stationId);
        checkTimeRange(from, to);
        if (limit < 1 || limit > MAX_LIMIT) {
            throw new InvalidRequestException("Parameter 'limit' muss zwischen 1 und " + MAX_LIMIT + " liegen");
        }

        List<Measurement> result = new ArrayList<>();
        for (Measurement m : filterByTime(stationId, from, to)) {
            if (warningLevel == null || m.getWarningLevel() == warningLevel) {
                result.add(m);
            }
        }
        Collections.reverse(result); // neueste zuerst
        return result.size() > limit ? result.subList(0, limit) : result;
    }

    public Statistics getStatistics(String stationId, Instant from, Instant to) {
        getStation(stationId);
        checkTimeRange(from, to);
        List<Measurement> list = filterByTime(stationId, from, to);

        Statistics st = new Statistics();
        st.setStationId(stationId);
        st.setFrom(from);
        st.setTo(to);
        st.setMeasurementCount(list.size());
        if (list.isEmpty()) {
            return st;
        }

        double min = Double.MAX_VALUE, max = 0, sumLevel = 0, sumFlow = 0, sumRain = 0;
        int warnings = 0, criticals = 0;
        for (Measurement m : list) {
            min = Math.min(min, m.getWaterLevel());
            max = Math.max(max, m.getWaterLevel());
            sumLevel += m.getWaterLevel();
            sumFlow += m.getFlowRate();
            sumRain += m.getRainfall();
            if (m.getWarningLevel() == WarningLevel.WARNING) warnings++;
            if (m.getWarningLevel() == WarningLevel.CRITICAL) criticals++;
        }
        st.setMinWaterLevel(min);
        st.setMaxWaterLevel(max);
        st.setAvgWaterLevel(round(sumLevel / list.size()));
        st.setAvgFlowRate(round(sumFlow / list.size()));
        st.setTotalRainfall(round(sumRain));
        st.setWarningCount(warnings);
        st.setCriticalCount(criticals);
        return st;
    }

    private List<Measurement> filterByTime(String stationId, Instant from, Instant to) {
        List<Measurement> result = new ArrayList<>();
        for (Measurement m : repository.findMeasurements(stationId)) {
            if (from != null && m.getTimestamp().isBefore(from)) continue;
            if (to != null && m.getTimestamp().isAfter(to)) continue;
            result.add(m);
        }
        return result;
    }

    private void checkTimeRange(Instant from, Instant to) {
        if (from != null && to != null && from.isAfter(to)) {
            throw new InvalidRequestException("Ungueltiger Zeitraum: 'from' (" + from + ") liegt nach 'to' (" + to + ")");
        }
    }

    private double round(double value) {
        return Math.round(value * 10) / 10.0;
    }
}
