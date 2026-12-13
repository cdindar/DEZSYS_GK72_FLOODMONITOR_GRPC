package com.example.floodmonitor.mapper;

import com.example.floodmonitor.exception.InvalidRequestException;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.model.WarningLevel;
import com.google.protobuf.Timestamp;

import java.time.Instant;

/** Uebersetzt zwischen Domain-Klassen (model) und generierten Protobuf-Klassen (grpc.v1). */
public class ProtoMapper {

    private ProtoMapper() {}

    public static com.example.floodmonitor.grpc.v1.Station toProto(Station s) {
        return com.example.floodmonitor.grpc.v1.Station.newBuilder()
                .setId(s.getId())
                .setName(s.getName())
                .setRiver(s.getRiver())
                .setLocation(com.example.floodmonitor.grpc.v1.Location.newBuilder()
                        .setLatitude(s.getLocation().getLatitude())
                        .setLongitude(s.getLocation().getLongitude()))
                .setNormalWaterLevel(s.getNormalWaterLevel())
                .setWarningWaterLevel(s.getWarningWaterLevel())
                .setCriticalWaterLevel(s.getCriticalWaterLevel())
                .setIsActive(s.getIsActive())
                .setStatus(toProto(s.getStatus()))
                .setCurrentWarningLevel(toProto(s.getCurrentWarningLevel()))
                .build();
    }

    public static com.example.floodmonitor.grpc.v1.Measurement toProto(Measurement m) {
        return com.example.floodmonitor.grpc.v1.Measurement.newBuilder()
                .setStationId(m.getStationId())
                .setTimestamp(toTimestamp(m.getTimestamp()))
                .setWaterLevel(m.getWaterLevel())
                .setFlowRate(m.getFlowRate())
                .setRainfall(m.getRainfall())
                .setTemperature(m.getTemperature())
                .setBatteryLevel(m.getBatteryLevel())
                .setStatus(toProto(m.getStatus()))
                .setWarningLevel(toProto(m.getWarningLevel()))
                .build();
    }

    public static Timestamp toTimestamp(Instant instant) {
        return Timestamp.newBuilder()
                .setSeconds(instant.getEpochSecond())
                .setNanos(instant.getNano())
                .build();
    }

    public static Instant toInstant(Timestamp timestamp) {
        return Instant.ofEpochSecond(timestamp.getSeconds(), timestamp.getNanos());
    }

    public static com.example.floodmonitor.grpc.v1.WarningLevel toProto(WarningLevel level) {
        return switch (level) {
            case NORMAL -> com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_NORMAL;
            case WARNING -> com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_WARNING;
            case CRITICAL -> com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_CRITICAL;
            case UNKNOWN -> com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_UNKNOWN;
        };
    }

    /** UNSPECIFIED -> null (= kein Filter). Unbekannte Zahlenwerte -> INVALID_ARGUMENT. */
    public static WarningLevel toDomain(com.example.floodmonitor.grpc.v1.WarningLevel level) {
        return switch (level) {
            case WARNING_LEVEL_UNSPECIFIED -> null;
            case WARNING_LEVEL_NORMAL -> WarningLevel.NORMAL;
            case WARNING_LEVEL_WARNING -> WarningLevel.WARNING;
            case WARNING_LEVEL_CRITICAL -> WarningLevel.CRITICAL;
            case WARNING_LEVEL_UNKNOWN -> WarningLevel.UNKNOWN;
            case UNRECOGNIZED -> throw new InvalidRequestException("Unbekannte Warnstufe");
        };
    }

    public static com.example.floodmonitor.grpc.v1.StationStatus toProto(StationStatus status) {
        return switch (status) {
            case ONLINE -> com.example.floodmonitor.grpc.v1.StationStatus.STATION_STATUS_ONLINE;
            case MAINTENANCE -> com.example.floodmonitor.grpc.v1.StationStatus.STATION_STATUS_MAINTENANCE;
            case OFFLINE -> com.example.floodmonitor.grpc.v1.StationStatus.STATION_STATUS_OFFLINE;
        };
    }
}
