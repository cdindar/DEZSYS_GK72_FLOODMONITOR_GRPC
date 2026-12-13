package com.example.floodmonitor.service;

import com.example.floodmonitor.model.Measurement;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Gibt jede neue Messung an alle angemeldeten Abonnenten weiter.
 * Ein Abo startet keinen eigenen Simulator, alle sehen dieselben Messungen.
 * CopyOnWriteArrayList: An-/Abmelden und Verteilen duerfen gleichzeitig passieren.
 */
@Component
public class MeasurementBroadcaster {

    private final List<Consumer<Measurement>> listeners = new CopyOnWriteArrayList<>();

    public void subscribe(Consumer<Measurement> listener) {
        listeners.add(listener);
    }

    public void unsubscribe(Consumer<Measurement> listener) {
        listeners.remove(listener);
    }

    public void publish(Measurement measurement) {
        for (Consumer<Measurement> listener : listeners) {
            listener.accept(measurement);
        }
    }

    public int getSubscriberCount() {
        return listeners.size();
    }
}
