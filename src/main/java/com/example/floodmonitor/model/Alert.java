package com.example.floodmonitor.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

import java.time.Instant;

@JacksonXmlRootElement(localName = "alert")
public class Alert {
    private String stationId;
    private String stationName;
    private String river;
    private WarningLevel warningLevel;
    private double waterLevel;
    private Instant timestamp;
    private String message;
    @JsonIgnore // nur fuer gRPC, REST bleibt wie in GK71
    private Measurement measurement;

    public Alert() {}

    public Alert(Station station, Measurement measurement) {
        this.stationId = station.getId();
        this.stationName = station.getName();
        this.river = station.getRiver();
        this.warningLevel = measurement.getWarningLevel();
        this.waterLevel = measurement.getWaterLevel();
        this.timestamp = measurement.getTimestamp();
        this.measurement = measurement;
        this.message = "Wasserstand " + measurement.getWaterLevel() + " cm an Station "
                + station.getName() + " (" + measurement.getWarningLevel() + ")";
    }

    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }
    public String getStationName() { return stationName; }
    public void setStationName(String stationName) { this.stationName = stationName; }
    public String getRiver() { return river; }
    public void setRiver(String river) { this.river = river; }
    public WarningLevel getWarningLevel() { return warningLevel; }
    public void setWarningLevel(WarningLevel warningLevel) { this.warningLevel = warningLevel; }
    public double getWaterLevel() { return waterLevel; }
    public void setWaterLevel(double waterLevel) { this.waterLevel = waterLevel; }
    public Instant getTimestamp() { return timestamp; }
    public void setTimestamp(Instant timestamp) { this.timestamp = timestamp; }
    public String getMessage() { return message; }
    public void setMessage(String message) { this.message = message; }
    @JsonIgnore
    public Measurement getMeasurement() { return measurement; }
}
