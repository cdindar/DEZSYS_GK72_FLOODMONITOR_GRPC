package com.example.floodmonitor;

import com.example.floodmonitor.grpc.FloodMonitorGrpcService;
import com.example.floodmonitor.grpc.GrpcExceptionInterceptor;
import com.example.floodmonitor.grpc.v1.FloodMonitorServiceGrpc;
import com.example.floodmonitor.grpc.v1.GetLatestMeasurementRequest;
import com.example.floodmonitor.grpc.v1.GetStationRequest;
import com.example.floodmonitor.grpc.v1.ListMeasurementsRequest;
import com.example.floodmonitor.grpc.v1.ListMeasurementsResponse;
import com.example.floodmonitor.grpc.v1.ListStationsRequest;
import com.example.floodmonitor.grpc.v1.SubscribeMeasurementsRequest;
import com.example.floodmonitor.mapper.ProtoMapper;
import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.Station;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.service.AlertService;
import com.example.floodmonitor.service.MeasurementBroadcaster;
import com.example.floodmonitor.service.SimulationService;
import com.example.floodmonitor.service.StationService;
import com.example.floodmonitor.service.WarningLevelService;
import io.grpc.ManagedChannel;
import io.grpc.Server;
import io.grpc.ServerInterceptors;
import io.grpc.Status;
import io.grpc.StatusRuntimeException;
import io.grpc.inprocess.InProcessChannelBuilder;
import io.grpc.inprocess.InProcessServerBuilder;
import io.grpc.stub.ClientCallStreamObserver;
import io.grpc.stub.ClientResponseObserver;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * gRPC-Integrationstests: In-Process-Server + generierte Stubs.
 * Feste Uhr, feste Testdaten, der Simulator laeuft nicht automatisch
 * (neue Messungen werden im Test mit simulator.record(...) erzeugt).
 */
class FloodMonitorGrpcTest {

    private static final Instant NOW = Instant.parse("2026-05-01T12:00:30Z");

    private final Clock clock = Clock.fixed(NOW, ZoneOffset.UTC);
    private StationRepository repository;
    private WarningLevelService warningLevelService;
    private MeasurementBroadcaster broadcaster;
    private SimulationService simulator;
    private Server server;
    private ManagedChannel channel;
    private FloodMonitorServiceGrpc.FloodMonitorServiceBlockingStub blockingStub;
    private FloodMonitorServiceGrpc.FloodMonitorServiceStub asyncStub;

    @BeforeEach
    void setUp() throws Exception {
        repository = new StationRepository();
        warningLevelService = new WarningLevelService(clock, Duration.ofSeconds(60));
        broadcaster = new MeasurementBroadcaster();
        simulator = new SimulationService(repository, warningLevelService, broadcaster, clock);

        // Testdaten ST-001 (Warnwert 400, kritisch 550)
        repository.addMeasurement(measurement("ST-001", "2026-05-01T08:00:00Z", 300));  // NORMAL
        repository.addMeasurement(measurement("ST-001", "2026-05-01T10:00:00Z", 420));  // WARNING
        repository.addMeasurement(measurement("ST-001", "2026-05-01T12:00:00Z", 600));  // CRITICAL

        startServer(new StationService(repository, warningLevelService));
    }

    private void startServer(StationService stationService) throws Exception {
        String name = InProcessServerBuilder.generateName();
        FloodMonitorGrpcService service = new FloodMonitorGrpcService(stationService,
                new AlertService(repository, warningLevelService), broadcaster);
        server = InProcessServerBuilder.forName(name)
                .addService(ServerInterceptors.intercept(service, new GrpcExceptionInterceptor()))
                .build().start();
        channel = InProcessChannelBuilder.forName(name).build();
        blockingStub = FloodMonitorServiceGrpc.newBlockingStub(channel);
        asyncStub = FloodMonitorServiceGrpc.newStub(channel);
    }

    @AfterEach
    void tearDown() {
        channel.shutdownNow();
        server.shutdownNow();
    }

    private Measurement measurement(String stationId, String time, double waterLevel) {
        Station station = repository.findById(stationId).orElseThrow();
        Measurement m = new Measurement();
        m.setStationId(stationId);
        m.setTimestamp(Instant.parse(time));
        m.setWaterLevel(waterLevel);
        m.setFlowRate(waterLevel * 2.5);
        m.setRainfall(5);
        m.setTemperature(12);
        m.setBatteryLevel(90);
        m.setStatus(StationStatus.ONLINE);
        m.setWarningLevel(warningLevelService.calculate(station, m));
        return m;
    }

    private void waitUntil(BooleanSupplier condition) throws InterruptedException {
        long end = System.currentTimeMillis() + 2000;
        while (!condition.getAsBoolean()) {
            if (System.currentTimeMillis() > end) throw new AssertionError("Bedingung nicht erfuellt");
            Thread.sleep(10);
        }
    }

    // ---------- Stationen ----------

    @Test
    void listAllStations() {
        assertEquals(4, blockingStub.listStations(ListStationsRequest.getDefaultInstance()).getStationsCount());
    }

    @Test
    void getExistingStation() {
        var station = blockingStub.getStation(GetStationRequest.newBuilder().setStationId("ST-002").build());
        assertEquals("Linz", station.getName());
        assertEquals("Donau", station.getRiver());
    }

    @Test
    void unknownStationIsNotFound() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> blockingStub.getStation(GetStationRequest.newBuilder().setStationId("ST-999").build()));
        assertEquals(Status.Code.NOT_FOUND, e.getStatus().getCode());
    }

    @Test
    void omittedIsActiveDiffersFromFalse() {
        var all = blockingStub.listStations(ListStationsRequest.newBuilder().build());
        var inactive = blockingStub.listStations(ListStationsRequest.newBuilder().setIsActive(false).build());
        assertEquals(4, all.getStationsCount());
        assertEquals(1, inactive.getStationsCount());
        assertEquals("ST-004", inactive.getStations(0).getId());
    }

    // ---------- Messungen ----------

    @Test
    void latestMeasurement() {
        var m = blockingStub.getLatestMeasurement(
                GetLatestMeasurementRequest.newBuilder().setStationId("ST-001").build());
        assertEquals(600.0, m.getWaterLevel());
        assertEquals(Instant.parse("2026-05-01T12:00:00Z").getEpochSecond(), m.getTimestamp().getSeconds());
        assertEquals(com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_CRITICAL, m.getWarningLevel());
    }

    @Test
    void filterMeasurementsByTimePeriod() {
        ListMeasurementsResponse response = blockingStub.listMeasurements(ListMeasurementsRequest.newBuilder()
                .setStationId("ST-001")
                .setFromTime(ProtoMapper.toTimestamp(Instant.parse("2026-05-01T09:00:00Z")))
                .setToTime(ProtoMapper.toTimestamp(Instant.parse("2026-05-01T11:00:00Z")))
                .build());
        assertEquals(1, response.getMeasurementsCount());
        assertEquals(420.0, response.getMeasurements(0).getWaterLevel());
    }

    @Test
    void rejectFromAfterTo() {
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> blockingStub.listMeasurements(ListMeasurementsRequest.newBuilder()
                        .setStationId("ST-001")
                        .setFromTime(ProtoMapper.toTimestamp(Instant.parse("2026-05-01T12:00:00Z")))
                        .setToTime(ProtoMapper.toTimestamp(Instant.parse("2026-05-01T08:00:00Z")))
                        .build()));
        assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
    }

    @Test
    void defaultLimitAndInvalidLimits() {
        for (int i = 0; i < 120; i++) {
            repository.addMeasurement(measurement("ST-002", "2026-05-01T10:00:00Z", 300));
        }
        var response = blockingStub.listMeasurements(
                ListMeasurementsRequest.newBuilder().setStationId("ST-002").build()); // limit nicht gesetzt
        assertEquals(100, response.getMeasurementsCount());

        for (int limit : new int[]{-1, 1001}) {
            StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                    () -> blockingStub.listMeasurements(ListMeasurementsRequest.newBuilder()
                            .setStationId("ST-002").setLimit(limit).build()));
            assertEquals(Status.Code.INVALID_ARGUMENT, e.getStatus().getCode());
        }
    }

    @Test
    void emptyListWhenNothingMatches() {
        var response = blockingStub.listMeasurements(ListMeasurementsRequest.newBuilder()
                .setStationId("ST-001")
                .setFromTime(ProtoMapper.toTimestamp(Instant.parse("2030-01-01T00:00:00Z")))
                .build());
        assertEquals(0, response.getMeasurementsCount());
    }

    // ---------- Deadline ----------

    @Test
    void deadlineExceededForDelayedRequest() throws Exception {
        tearDown();
        // StationService, der absichtlich langsam antwortet
        startServer(new StationService(repository, warningLevelService) {
            @Override
            public List<Station> getStations(String river, Boolean isActive, WarningLevel warningLevel) {
                try {
                    Thread.sleep(1000);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                }
                return super.getStations(river, isActive, warningLevel);
            }
        });
        StatusRuntimeException e = assertThrows(StatusRuntimeException.class,
                () -> blockingStub.withDeadlineAfter(100, TimeUnit.MILLISECONDS)
                        .listStations(ListStationsRequest.getDefaultInstance()));
        assertEquals(Status.Code.DEADLINE_EXCEEDED, e.getStatus().getCode());
    }

    // ---------- Live-Abo ----------

    /** Startet ein Abo, sammelt die Messungen in einer Queue und liefert den Observer zum Abbrechen. */
    private ClientCallStreamObserver<SubscribeMeasurementsRequest> subscribe(
            SubscribeMeasurementsRequest request,
            BlockingQueue<com.example.floodmonitor.grpc.v1.Measurement> received) throws InterruptedException {
        ClientCallStreamObserver<SubscribeMeasurementsRequest>[] call = new ClientCallStreamObserver[1];
        asyncStub.subscribeMeasurements(request,
                new ClientResponseObserver<SubscribeMeasurementsRequest, com.example.floodmonitor.grpc.v1.Measurement>() {
                    public void beforeStart(ClientCallStreamObserver<SubscribeMeasurementsRequest> requestStream) {
                        call[0] = requestStream;
                    }
                    public void onNext(com.example.floodmonitor.grpc.v1.Measurement m) { received.add(m); }
                    public void onError(Throwable t) { }
                    public void onCompleted() { }
                });
        waitUntil(() -> broadcaster.getSubscriberCount() == 1); // Abo ist beim Server angemeldet
        return call[0];
    }

    @Test
    void subscriptionDeliversMultipleNewMeasurements() throws Exception {
        BlockingQueue<com.example.floodmonitor.grpc.v1.Measurement> received = new LinkedBlockingQueue<>();
        subscribe(SubscribeMeasurementsRequest.newBuilder().setStationId("ST-001").build(), received);

        Station st1 = repository.findById("ST-001").orElseThrow();
        simulator.record(st1, measurement("ST-001", "2026-05-01T12:00:10Z", 310));
        simulator.record(st1, measurement("ST-001", "2026-05-01T12:00:20Z", 320));
        simulator.record(st1, measurement("ST-001", "2026-05-01T12:00:30Z", 330));

        assertEquals(310.0, received.poll(2, TimeUnit.SECONDS).getWaterLevel());
        assertEquals(320.0, received.poll(2, TimeUnit.SECONDS).getWaterLevel());
        assertEquals(330.0, received.poll(2, TimeUnit.SECONDS).getWaterLevel());
        assertTrue(received.isEmpty()); // keine alten Messungen nachgeliefert
    }

    @Test
    void subscriptionExcludesOtherStationsAndWarningLevels() throws Exception {
        BlockingQueue<com.example.floodmonitor.grpc.v1.Measurement> received = new LinkedBlockingQueue<>();
        subscribe(SubscribeMeasurementsRequest.newBuilder().setStationId("ST-001")
                .setWarningLevel(com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_WARNING).build(), received);

        simulator.record(repository.findById("ST-002").orElseThrow(), measurement("ST-002", "2026-05-01T12:00:10Z", 520));
        Station st1 = repository.findById("ST-001").orElseThrow();
        simulator.record(st1, measurement("ST-001", "2026-05-01T12:00:20Z", 300)); // NORMAL
        simulator.record(st1, measurement("ST-001", "2026-05-01T12:00:30Z", 450)); // WARNING

        var m = received.poll(2, TimeUnit.SECONDS);
        assertEquals("ST-001", m.getStationId());
        assertEquals(450.0, m.getWaterLevel());
        assertNull(received.poll(300, TimeUnit.MILLISECONDS));
    }

    @Test
    void subscriptionRemovedAfterClientCancel() throws Exception {
        var call = subscribe(SubscribeMeasurementsRequest.newBuilder().setStationId("ST-001").build(),
                new LinkedBlockingQueue<>());
        assertEquals(1, broadcaster.getSubscriberCount());

        call.cancel("Client bricht ab", null);

        waitUntil(() -> broadcaster.getSubscriberCount() == 0);
    }

    // ---------- Mapping ----------

    @Test
    void mappingPreservesTimestampAndEnums() {
        Measurement m = measurement("ST-001", "2026-05-01T12:00:00Z", 600);
        m.setTimestamp(Instant.parse("2026-05-01T12:00:00.123456789Z"));
        m.setStatus(StationStatus.MAINTENANCE);

        var proto = ProtoMapper.toProto(m);

        assertEquals(m.getTimestamp(), ProtoMapper.toInstant(proto.getTimestamp()));
        assertEquals(com.example.floodmonitor.grpc.v1.StationStatus.STATION_STATUS_MAINTENANCE, proto.getStatus());
        assertEquals(com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_CRITICAL, proto.getWarningLevel());
        for (WarningLevel level : WarningLevel.values()) {
            assertEquals(level, ProtoMapper.toDomain(ProtoMapper.toProto(level)));
        }
        assertNull(ProtoMapper.toDomain(com.example.floodmonitor.grpc.v1.WarningLevel.WARNING_LEVEL_UNSPECIFIED));
    }
}
