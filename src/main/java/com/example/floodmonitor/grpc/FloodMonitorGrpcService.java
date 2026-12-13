package com.example.floodmonitor.grpc;

import com.example.floodmonitor.exception.InvalidRequestException;
import com.example.floodmonitor.grpc.v1.FloodMonitorServiceGrpc;
import com.example.floodmonitor.grpc.v1.GetLatestMeasurementRequest;
import com.example.floodmonitor.grpc.v1.GetStationRequest;
import com.example.floodmonitor.grpc.v1.ListAlertsRequest;
import com.example.floodmonitor.grpc.v1.ListAlertsResponse;
import com.example.floodmonitor.grpc.v1.ListMeasurementsRequest;
import com.example.floodmonitor.grpc.v1.ListMeasurementsResponse;
import com.example.floodmonitor.grpc.v1.ListStationsRequest;
import com.example.floodmonitor.grpc.v1.ListStationsResponse;
import com.example.floodmonitor.grpc.v1.Measurement;
import com.example.floodmonitor.grpc.v1.Station;
import com.example.floodmonitor.grpc.v1.SubscribeMeasurementsRequest;
import com.example.floodmonitor.mapper.ProtoMapper;
import com.example.floodmonitor.model.Alert;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.service.AlertService;
import com.example.floodmonitor.service.MeasurementBroadcaster;
import com.example.floodmonitor.service.StationService;
import io.grpc.stub.ServerCallStreamObserver;
import io.grpc.stub.StreamObserver;
import org.springframework.stereotype.Component;

import java.time.Instant;

/**
 * gRPC-Schnittstelle. Liest die Requests aus, ruft die Services auf (dieselben wie REST)
 * und wandelt das Ergebnis mit dem ProtoMapper um. Fehler werden als Exception geworfen
 * und vom GrpcExceptionInterceptor in einen Statuscode uebersetzt.
 */
@Component
public class FloodMonitorGrpcService extends FloodMonitorServiceGrpc.FloodMonitorServiceImplBase {

    private final StationService stationService;
    private final AlertService alertService;
    private final MeasurementBroadcaster broadcaster;

    public FloodMonitorGrpcService(StationService stationService, AlertService alertService,
                                   MeasurementBroadcaster broadcaster) {
        this.stationService = stationService;
        this.alertService = alertService;
        this.broadcaster = broadcaster;
    }

    @Override
    public void listStations(ListStationsRequest request, StreamObserver<ListStationsResponse> responseObserver) {
        String river = request.getRiver().isEmpty() ? null : request.getRiver();
        Boolean isActive = request.hasIsActive() ? request.getIsActive() : null; // optional-Feld
        WarningLevel level = ProtoMapper.toDomain(request.getWarningLevel());

        ListStationsResponse.Builder response = ListStationsResponse.newBuilder();
        for (com.example.floodmonitor.model.Station s : stationService.getStations(river, isActive, level)) {
            response.addStations(ProtoMapper.toProto(s));
        }
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }

    @Override
    public void getStation(GetStationRequest request, StreamObserver<Station> responseObserver) {
        responseObserver.onNext(ProtoMapper.toProto(stationService.getStation(request.getStationId())));
        responseObserver.onCompleted();
    }

    @Override
    public void getLatestMeasurement(GetLatestMeasurementRequest request, StreamObserver<Measurement> responseObserver) {
        responseObserver.onNext(ProtoMapper.toProto(stationService.getLatestMeasurement(request.getStationId())));
        responseObserver.onCompleted();
    }

    @Override
    public void listMeasurements(ListMeasurementsRequest request,
                                 StreamObserver<ListMeasurementsResponse> responseObserver) {
        Instant from = request.hasFromTime() ? ProtoMapper.toInstant(request.getFromTime()) : null;
        Instant to = request.hasToTime() ? ProtoMapper.toInstant(request.getToTime()) : null;
        int limit = request.getLimit() == 0 ? StationService.DEFAULT_LIMIT : request.getLimit();
        WarningLevel level = ProtoMapper.toDomain(request.getWarningLevel());

        ListMeasurementsResponse.Builder response = ListMeasurementsResponse.newBuilder();
        for (com.example.floodmonitor.model.Measurement m :
                stationService.getMeasurements(request.getStationId(), from, to, limit, level)) {
            response.addMeasurements(ProtoMapper.toProto(m));
        }
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }

    @Override
    public void listAlerts(ListAlertsRequest request, StreamObserver<ListAlertsResponse> responseObserver) {
        String river = request.getRiver().isEmpty() ? null : request.getRiver();
        WarningLevel level = ProtoMapper.toDomain(request.getWarningLevel());
        if (level == WarningLevel.NORMAL || level == WarningLevel.UNKNOWN) {
            throw new InvalidRequestException("Alerts koennen nur nach WARNING oder CRITICAL gefiltert werden");
        }

        ListAlertsResponse.Builder response = ListAlertsResponse.newBuilder();
        for (Alert alert : alertService.getAlerts(level, river)) {
            response.addAlerts(ProtoMapper.toProto(alert.getMeasurement()));
            if (alert.getWarningLevel() == WarningLevel.CRITICAL) {
                response.setCriticalCount(response.getCriticalCount() + 1);
            }
        }
        responseObserver.onNext(response.build());
        responseObserver.onCompleted();
    }

    @Override
    public void subscribeMeasurements(SubscribeMeasurementsRequest request,
                                      StreamObserver<Measurement> responseObserver) {
        // zuerst pruefen, erst dann anmelden (wirft INVALID_ARGUMENT / NOT_FOUND)
        String stationId = request.getStationId();
        stationService.getStation(stationId);
        WarningLevel level = ProtoMapper.toDomain(request.getWarningLevel());

        new MeasurementStream((ServerCallStreamObserver<Measurement>) responseObserver,
                stationId, level, broadcaster).start();
    }
}
