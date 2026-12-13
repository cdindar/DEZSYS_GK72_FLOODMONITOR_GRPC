package com.example.floodmonitor;

import com.example.floodmonitor.model.Measurement;
import com.example.floodmonitor.model.StationStatus;
import com.example.floodmonitor.repository.StationRepository;
import com.example.floodmonitor.service.WarningLevelService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.xpath;

// Simulation aus -> keine zufaelligen Werte, die Tests sind immer gleich
@SpringBootTest(properties = {"simulation.enabled=false", "grpc.server.port=0"})
@AutoConfigureMockMvc
class StationControllerTest {

    /** Feste Uhr kurz nach der letzten Testmessung (12:00), damit sie nicht als veraltet gilt. */
    @TestConfiguration
    static class FixedClock {
        @Bean
        @Primary
        Clock testClock() {
            return Clock.fixed(Instant.parse("2026-05-01T12:00:30Z"), ZoneOffset.UTC);
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private StationRepository repository;

    @Autowired
    private WarningLevelService warningLevelService;

    /** Feste Testdaten fuer ST-001 (Warnwert 400, kritisch 550). */
    @BeforeEach
    void setUp() {
        repository.clearMeasurements();
        addMeasurement("2026-05-01T08:00:00Z", 300);  // NORMAL
        addMeasurement("2026-05-01T10:00:00Z", 420);  // WARNING
        addMeasurement("2026-05-01T12:00:00Z", 600);  // CRITICAL
    }

    private void addMeasurement(String time, double waterLevel) {
        Measurement m = new Measurement();
        m.setStationId("ST-001");
        m.setTimestamp(Instant.parse(time));
        m.setWaterLevel(waterLevel);
        m.setFlowRate(waterLevel * 2.5);
        m.setRainfall(5);
        m.setTemperature(12);
        m.setBatteryLevel(90);
        m.setStatus(StationStatus.ONLINE);
        m.setWarningLevel(warningLevelService.calculate(repository.findById("ST-001").get(), m));
        repository.addMeasurement(m);
    }

    @Test
    void allStationsAsJson() throws Exception {
        mvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_JSON))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].id").value("ST-001"));
    }

    @Test
    void allStationsAsXml() throws Exception {
        mvc.perform(get("/api/v1/stations").accept(MediaType.APPLICATION_XML))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_XML))
                .andExpect(xpath("/List/item[1]/id").string("ST-001"));
    }

    @Test
    void jsonIsDefaultWithoutAcceptHeader() throws Exception {
        mvc.perform(get("/api/v1/stations"))
                .andExpect(status().isOk())
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON));
    }

    @Test
    void existingStation() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-002"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.name").value("Linz"))
                .andExpect(jsonPath("$.river").value("Donau"));
    }

    @Test
    void unknownStation() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-999"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404))
                .andExpect(jsonPath("$.message").value("Station ST-999 wurde nicht gefunden"))
                .andExpect(jsonPath("$.path").value("/api/v1/stations/ST-999"));
    }

    @Test
    void latestMeasurement() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements/latest"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timestamp").value("2026-05-01T12:00:00Z"))
                .andExpect(jsonPath("$.waterLevel").value(600.0))
                .andExpect(jsonPath("$.warningLevel").value("CRITICAL"));
    }

    @Test
    void filterByTimeRange() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("from", "2026-05-01T09:00:00Z")
                        .param("to", "2026-05-01T11:00:00Z"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].waterLevel").value(420.0))
                .andExpect(jsonPath("$[0].warningLevel").value("WARNING"));
    }

    @Test
    void filterByWarningLevel() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("warningLevel", "NORMAL"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].waterLevel").value(300.0));
    }

    @Test
    void invalidTimeRange() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements")
                        .param("from", "2026-05-01T12:00:00Z")
                        .param("to", "2026-05-01T08:00:00Z"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value(containsString("Zeitraum")));
    }

    @Test
    void invalidDateFormat() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("from", "gestern"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void invalidWarningLevel() throws Exception {
        mvc.perform(get("/api/v1/stations").param("warningLevel", "HIGH"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void unsupportedFormat() throws Exception {
        mvc.perform(get("/api/v1/stations").accept(MediaType.TEXT_PLAIN))
                .andExpect(status().isNotAcceptable());
    }

    @Test
    void maximumLimit() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("limit", "1000"))
                .andExpect(status().isOk());
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("limit", "1001"))
                .andExpect(status().isBadRequest());
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("limit", "-1"))
                .andExpect(status().isBadRequest());
    }

    @Test
    void limitReturnsNewestFirst() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/measurements").param("limit", "2"))
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].waterLevel").value(600.0));
    }

    @Test
    void alertsOnlyWarningOrCritical() throws Exception {
        // die letzte Messung von ST-001 ist CRITICAL -> genau 1 Warnung
        mvc.perform(get("/api/v1/alerts"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(1))
                .andExpect(jsonPath("$[0].stationId").value("ST-001"))
                .andExpect(jsonPath("$[0].warningLevel").value("CRITICAL"));
        mvc.perform(get("/api/v1/alerts").param("warningLevel", "WARNING"))
                .andExpect(jsonPath("$.length()").value(0));
    }

    @Test
    void statistics() throws Exception {
        mvc.perform(get("/api/v1/stations/ST-001/statistics"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.minWaterLevel").value(300.0))
                .andExpect(jsonPath("$.maxWaterLevel").value(600.0))
                .andExpect(jsonPath("$.avgWaterLevel").value(440.0))
                .andExpect(jsonPath("$.totalRainfall").value(15.0))
                .andExpect(jsonPath("$.measurementCount").value(3))
                .andExpect(jsonPath("$.warningCount").value(1))
                .andExpect(jsonPath("$.criticalCount").value(1));
    }
}
