package com.example.floodmonitor.model;

import com.fasterxml.jackson.dataformat.xml.annotation.JacksonXmlRootElement;

import java.time.Instant;

@JacksonXmlRootElement(localName = "statistics")
public class Statistics {
    private String stationId;
    private Instant from;               // null = ohne Untergrenze
    private Instant to;                 // null = ohne Obergrenze
    private double minWaterLevel;
    private double maxWaterLevel;
    private double avgWaterLevel;
    private double avgFlowRate;
    private double totalRainfall;
    private int measurementCount;
    private int warningCount;           // Messungen mit Warnstufe WARNING
    private int criticalCount;          // Messungen mit Warnstufe CRITICAL

    public String getStationId() { return stationId; }
    public void setStationId(String stationId) { this.stationId = stationId; }
    public Instant getFrom() { return from; }
    public void setFrom(Instant from) { this.from = from; }
    public Instant getTo() { return to; }
    public void setTo(Instant to) { this.to = to; }
    public double getMinWaterLevel() { return minWaterLevel; }
    public void setMinWaterLevel(double minWaterLevel) { this.minWaterLevel = minWaterLevel; }
    public double getMaxWaterLevel() { return maxWaterLevel; }
    public void setMaxWaterLevel(double maxWaterLevel) { this.maxWaterLevel = maxWaterLevel; }
    public double getAvgWaterLevel() { return avgWaterLevel; }
    public void setAvgWaterLevel(double avgWaterLevel) { this.avgWaterLevel = avgWaterLevel; }
    public double getAvgFlowRate() { return avgFlowRate; }
    public void setAvgFlowRate(double avgFlowRate) { this.avgFlowRate = avgFlowRate; }
    public double getTotalRainfall() { return totalRainfall; }
    public void setTotalRainfall(double totalRainfall) { this.totalRainfall = totalRainfall; }
    public int getMeasurementCount() { return measurementCount; }
    public void setMeasurementCount(int measurementCount) { this.measurementCount = measurementCount; }
    public int getWarningCount() { return warningCount; }
    public void setWarningCount(int warningCount) { this.warningCount = warningCount; }
    public int getCriticalCount() { return criticalCount; }
    public void setCriticalCount(int criticalCount) { this.criticalCount = criticalCount; }
}
