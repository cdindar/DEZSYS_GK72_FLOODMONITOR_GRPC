package com.example.floodmonitor;

import io.swagger.v3.oas.annotations.OpenAPIDefinition;
import io.swagger.v3.oas.annotations.info.Info;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableScheduling
@OpenAPIDefinition(info = @Info(title = "Flood Monitor API", version = "v1",
        description = "REST-Schnittstelle eines Hochwasser-Fruehwarnsystems. "
                + "Alle Endpunkte liefern JSON (Standard) oder XML (Accept: application/xml). "
                + "Es ist keine Authentifizierung erforderlich."))
public class FloodMonitorApplication {
    public static void main(String[] args) {
        SpringApplication.run(FloodMonitorApplication.class, args);
    }
}
