package com.example.floodmonitor.grpc;

import com.example.floodmonitor.grpc.v1.Measurement;
import com.example.floodmonitor.mapper.ProtoMapper;
import com.example.floodmonitor.model.WarningLevel;
import com.example.floodmonitor.service.MeasurementBroadcaster;
import io.grpc.Status;
import io.grpc.stub.ServerCallStreamObserver;

import java.util.Queue;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.function.Consumer;

/**
 * Ein Live-Abo eines Clients (SubscribeMeasurements).
 *
 * - Neue Messungen kommen in eine begrenzte Queue (max. 100). Ist sie voll, weil der
 *   Client zu langsam liest, wird das Abo mit RESOURCE_EXHAUSTED beendet.
 * - Gesendet wird nur, solange der Client bereit ist (isReady), sonst wartet die Queue.
 * - Bricht der Client ab oder laeuft seine Deadline ab, ruft gRPC den Cancel-Handler auf:
 *   das Abo wird abgemeldet und danach nichts mehr gesendet.
 * - Alle Zugriffe auf den Observer sind synchronized (Simulator-Thread und gRPC-Threads).
 */
public class MeasurementStream {

    private static final int MAX_QUEUE_SIZE = 100;

    private final ServerCallStreamObserver<Measurement> observer;
    private final String stationId;
    private final WarningLevel warningLevel; // null = alle
    private final MeasurementBroadcaster broadcaster;
    private final Queue<com.example.floodmonitor.model.Measurement> queue = new ArrayBlockingQueue<>(MAX_QUEUE_SIZE);
    private final Consumer<com.example.floodmonitor.model.Measurement> listener = this::onMeasurement;
    private boolean closed = false;

    public MeasurementStream(ServerCallStreamObserver<Measurement> observer, String stationId,
                             WarningLevel warningLevel, MeasurementBroadcaster broadcaster) {
        this.observer = observer;
        this.stationId = stationId;
        this.warningLevel = warningLevel;
        this.broadcaster = broadcaster;
    }

    public void start() {
        observer.setOnCancelHandler(this::cancel);  // Client-Abbruch oder Deadline
        observer.setOnReadyHandler(this::send);     // Client kann wieder empfangen
        broadcaster.subscribe(listener);            // ab jetzt kommen neue Messungen
    }

    /** Wird vom Simulator-Thread fuer jede neue Messung aufgerufen. */
    private synchronized void onMeasurement(com.example.floodmonitor.model.Measurement m) {
        if (closed || !m.getStationId().equals(stationId)) return;
        if (warningLevel != null && m.getWarningLevel() != warningLevel) return;

        if (!queue.offer(m)) { // Queue voll -> Client zu langsam
            closed = true;
            broadcaster.unsubscribe(listener);
            observer.onError(Status.RESOURCE_EXHAUSTED
                    .withDescription("Client liest zu langsam, Abo beendet").asRuntimeException());
            return;
        }
        send();
    }

    /** Sendet aus der Queue, solange der Client bereit ist. */
    private synchronized void send() {
        while (!closed && observer.isReady() && !queue.isEmpty()) {
            observer.onNext(ProtoMapper.toProto(queue.poll()));
        }
    }

    /** Client hat abgebrochen: abmelden, nichts mehr senden (kein onError/onCompleted noetig). */
    private synchronized void cancel() {
        closed = true;
        broadcaster.unsubscribe(listener);
        queue.clear();
    }
}
