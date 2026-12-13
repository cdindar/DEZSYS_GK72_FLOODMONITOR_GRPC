package com.example.floodmonitor.service;

import com.example.floodmonitor.model.Alert;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.repository.StationRepository;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;

/**
 * Aktuelle Warnungen: die neueste Messung einer Station, wenn ihre aktuelle Warnstufe
 * WARNING oder CRITICAL ist und die Messung nicht veraltet ist.
 */
@Service
public class AlertService {

    private final StationRepository repository;
    private final WarningLevelService warningLevelService;

    public AlertService(StationRepository repository, WarningLevelService warningLevelService) {
        this.repository = repository;
        this.warningLevelService = warningLevelService;
    }

    public List<Alert> getAlerts(WarningLevel warningLevel, String river) {
        List<Alert> alerts = new ArrayList<>();
        for (Station s : repository.findAll()) {
            if (river != null && !s.getRiver().equalsIgnoreCase(river)) continue;
            Measurement latest = repository.findLatestMeasurement(s.getId()).orElse(null);
            WarningLevel level = warningLevelService.effectiveLevel(s, latest); // UNKNOWN wenn keine/veraltet
            if (level != WarningLevel.WARNING && level != WarningLevel.CRITICAL) continue;
            if (warningLevel != null && level != warningLevel) continue;
            alerts.add(new Alert(s, latest));
        }
        return alerts;
    }
}
