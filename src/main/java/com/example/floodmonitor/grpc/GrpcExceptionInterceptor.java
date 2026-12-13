package com.example.floodmonitor.grpc;

import com.example.floodmonitor.exception.InvalidRequestException;
import com.example.floodmonitor.exception.NotFoundException;
import io.grpc.ForwardingServerCallListener;
import io.grpc.Metadata;
import io.grpc.ServerCall;
import io.grpc.ServerCallHandler;
import io.grpc.ServerInterceptor;
import io.grpc.Status;
import org.springframework.stereotype.Component;

/**
 * Zentrale Fehlerbehandlung fuer gRPC: Exceptions aus den Services werden
 * in gRPC-Statuscodes umgewandelt. Stacktraces gehen nie an den Client.
 */
@Component
public class GrpcExceptionInterceptor implements ServerInterceptor {

    @Override
    public <Q, R> ServerCall.Listener<Q> interceptCall(ServerCall<Q, R> call, Metadata headers,
                                                       ServerCallHandler<Q, R> next) {
        ServerCall.Listener<Q> listener = next.startCall(call, headers);
        return new ForwardingServerCallListener.SimpleForwardingServerCallListener<>(listener) {
            @Override
            public void onHalfClose() {
                try {
                    super.onHalfClose(); // hier laeuft die Service-Methode
                } catch (RuntimeException e) {
                    call.close(toStatus(e), new Metadata());
                }
            }
        };
    }

    public static Status toStatus(RuntimeException e) {
        if (e instanceof InvalidRequestException) {
            return Status.INVALID_ARGUMENT.withDescription(e.getMessage());
        }
        if (e instanceof NotFoundException) {
            return Status.NOT_FOUND.withDescription(e.getMessage());
        }
        e.printStackTrace(); // nur im Server-Log
        return Status.INTERNAL.withDescription("Interner Serverfehler");
    }
}
