package com.example.floodmonitor.grpc;

import io.grpc.BindableService;
import io.grpc.Server;
import io.grpc.ServerBuilder;
import io.grpc.ServerInterceptor;
import io.grpc.ServerInterceptors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.SmartLifecycle;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.List;

/**
 * Startet den gRPC-Server zusammen mit Spring und stoppt ihn beim Beenden.
 * Alle gRPC-Services und Interceptoren werden von Spring uebergeben.
 */
@Component
public class GrpcServerRunner implements SmartLifecycle {

    private final List<BindableService> services;
    private final List<ServerInterceptor> interceptors;
    private final int port;
    private Server server;

    public GrpcServerRunner(List<BindableService> services, List<ServerInterceptor> interceptors,
                            @Value("${grpc.server.port:9090}") int port) {
        this.services = services;
        this.interceptors = interceptors;
        this.port = port;
    }

    @Override
    public void start() {
        ServerBuilder<?> builder = ServerBuilder.forPort(port);
        for (BindableService service : services) {
            builder.addService(ServerInterceptors.intercept(service, interceptors));
        }
        try {
            server = builder.build().start();
        } catch (IOException e) {
            throw new IllegalStateException("gRPC-Server konnte nicht starten", e);
        }
        System.out.println("gRPC-Server laeuft auf Port " + port);
    }

    @Override
    public void stop() {
        server.shutdownNow();
    }

    @Override
    public boolean isRunning() {
        return server != null && !server.isShutdown();
    }
}
