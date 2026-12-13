# Flood Monitor gRPC

Erweiterung von [GK71 Flood Monitor REST](https://github.com/cdindar/DEZSYS_GK71_FLOODMONITOR_REST) um eine gRPC-Schnittstelle. Der Java-Server (Spring Boot) simuliert Messwerte von Hochwasser-Messstationen. Ein Python-Client fragt Stationen, Messungen und Warnungen über gRPC ab und kann neue Messungen live abonnieren (Server-Streaming). Die REST-Schnittstelle und der Webclient aus GK71 bleiben erhalten.

## Starten

**Server** (gRPC auf Port 9090, REST/Webclient auf Port 8080):

```powershell
.\gradlew.bat bootRun
```

**Python-Client** (zweites Terminal, Server muss laufen):

```powershell
cd client
py -m venv .venv
.venv\Scripts\python -m pip install -r requirements.txt
.venv\Scripts\python -m grpc_tools.protoc -I ..\src\main\proto --python_out=. --grpc_python_out=. flood_monitor.proto
.venv\Scripts\python flood_client.py stations
```

Die Zeilen 2–4 sind nur beim ersten Mal nötig. Server-Adresse mit `--server host:port` (Standard `localhost:9090`).

**Build und Tests** (erzeugt den Protobuf-/gRPC-Code automatisch, `protoc` muss nicht installiert sein):

```powershell
.\gradlew.bat clean build
```

Konfiguration in `application.properties`:

| Eigenschaft | Standard | Bedeutung |
|---|---|---|
| `grpc.server.port` | 9090 | Port des gRPC-Servers |
| `server.port` | 8080 | Port für REST und Webclient |
| `simulation.interval` | 10000 | Simulationsintervall in ms |
| `simulation.enabled` | true | Simulation ein/aus |
| `warning.max-measurement-age` | PT60S | ab diesem Alter gilt eine Messung als veraltet |

Port beim Start ändern: `.\gradlew.bat bootRun --args="--grpc.server.port=9191"`

## Architektur

```
Python-Client --gRPC:9090--> grpc (FloodMonitorGrpcService) --mapper--+
Webclient     --REST:8080--> controller ------------------------------+--> service --> repository --> model
```

- **model** – Station, Location, Measurement, WarningLevel, StationStatus, Alert, Statistics
- **repository** – speichert Stationen und Messungen im Arbeitsspeicher
- **service** – Logik, Simulation, Warnstufenberechnung, Verteilung neuer Messungen (`MeasurementBroadcaster`)
- **controller** – REST-Endpunkte (aus GK71)
- **src/main/proto** – gRPC-Vertrag `flood_monitor.proto`
- **mapper** – `ProtoMapper`: Umwandlung Domain-Klassen ↔ Protobuf-Klassen
- **grpc** – gRPC-Service, Server-Start, zentrale Fehlerbehandlung (Interceptor), Live-Stream
- **exception** – Exceptions und REST-Fehlerbehandlung
- **client** – Python-Kommandozeilen-Client

REST und gRPC verwenden dieselben Services und dasselbe Repository. Die gRPC-Schicht enthält keine Fachlogik.

## Datenmodell und Mapping

- **Station:** id, name, river, location (latitude, longitude), normalWaterLevel, warningWaterLevel, criticalWaterLevel, isActive, status, currentWarningLevel
- **Measurement:** stationId, timestamp, waterLevel (cm), flowRate (m³/s), rainfall (mm/h), temperature (°C), batteryLevel (%), status, warningLevel

Stationen: ST-001 Wien (Donau), ST-002 Linz (Donau), ST-003 Salzburg (Salzach), ST-004 Innsbruck (Inn, inaktiv)

Die Domain-Klassen (`model`) und die generierten Protobuf-Klassen (`grpc.v1`) sind getrennt. Der `ProtoMapper` übersetzt:

| Domain (Java) | Protobuf |
|---|---|
| `Instant` | `google.protobuf.Timestamp` (Sekunden + Nanosekunden, UTC) |
| `WarningLevel.NORMAL` / `WARNING` / `CRITICAL` / `UNKNOWN` | `WARNING_LEVEL_NORMAL` / `_WARNING` / `_CRITICAL` / `_UNKNOWN` |
| `null` (kein Filter) | `WARNING_LEVEL_UNSPECIFIED` (= 0) |
| `StationStatus.ONLINE` / `MAINTENANCE` / `OFFLINE` | `STATION_STATUS_ONLINE` / `_MAINTENANCE` / `_OFFLINE` |
| camelCase (`waterLevel`) | snake_case (`water_level`) |

Enum-Konventionen: Werte mit Präfix (`WARNING_LEVEL_`), 0 ist immer `UNSPECIFIED` (= nicht angegeben). `UNKNOWN` ist ein echter Zustand (keine aktuelle Messung). Unbekannte Zahlenwerte → `INVALID_ARGUMENT`.

## Simulationsregeln

- Jede neue Messung baut auf der vorherigen auf.
- Regen über 5 mm/h erhöht den Wasserstand, darunter sinkt er langsam Richtung Normalwert.
- Durchflussmenge ≈ Wasserstand × 2,5.
- Wasserstand nie negativ, Akku zwischen 0 und 100 %.
- Akku unter 10 % → MAINTENANCE, danach Akku getauscht → ONLINE.
- Inaktive Stationen bekommen keine Messungen.
- Es gibt **einen** Simulator für alle. Jede neue Messung wird gespeichert und danach an alle Abonnenten verteilt. Ein Abo startet keinen eigenen Simulator.
- Die Zeit kommt aus einer `Clock`, damit Tests eine feste Uhr verwenden können.

## Warnstufe

| Bedingung | Warnstufe |
|---|---|
| Wasserstand < Warnwert | NORMAL |
| Wasserstand ≥ Warnwert und < kritischer Wert | WARNING |
| Wasserstand ≥ kritischer Wert | CRITICAL |
| keine Messung, ungültiger Wert oder neueste Messung **älter als 60 s** | UNKNOWN |

Die Warnstufe wird nur am Server berechnet. Eine Messung gilt als **veraltet**, wenn sie älter als `warning.max-measurement-age` (60 s = 6 Simulationsintervalle) ist. Die gespeicherte Warnstufe einer Messung bleibt unverändert (Historie). Die aktuelle Warnstufe einer Station wird bei jeder Abfrage neu berechnet und ist bei veralteter Messung UNKNOWN.

Ein **Alert** ist die neueste Messung einer Station mit WARNING oder CRITICAL, die nicht veraltet ist.

## gRPC-Schnittstelle

Vertrag: [`src/main/proto/flood_monitor.proto`](src/main/proto/flood_monitor.proto), Paket `floodmonitor.v1`

| RPC | Typ | Request-Felder (Filter) | Antwort |
|---|---|---|---|
| `ListStations` | Unary | `river`, `optional is_active`, `warning_level` | `ListStationsResponse` |
| `GetStation` | Unary | `station_id` | `Station` |
| `GetLatestMeasurement` | Unary | `station_id` | `Measurement` |
| `ListMeasurements` | Unary | `station_id`, `from_time`, `to_time`, `limit`, `warning_level` | `ListMeasurementsResponse` |
| `ListAlerts` | Unary | `river`, `warning_level` | `ListAlertsResponse` (`alerts`, `critical_count`) |
| `SubscribeMeasurements` | Server-Streaming | `station_id`, `warning_level` | `stream Measurement` |

- Leerer Text / `UNSPECIFIED` = kein Filter.
- `is_active` ist `optional`: nicht gesetzt = alle Stationen, `false` = nur inaktive.
- `limit`: 0 = Standard 100, erlaubt 1–1000.
- `from_time`/`to_time` statt `from`/`to`, weil `from` in Python ein Schlüsselwort ist.

### Statuscodes

| Situation | gRPC-Status |
|---|---|
| Erfolg | OK |
| Station-ID fehlt, `from` nach `to`, `limit` außerhalb 1–1000, ungültiger Filter | INVALID_ARGUMENT |
| Station oder Messung nicht gefunden | NOT_FOUND |
| Deadline des Clients abgelaufen | DEADLINE_EXCEEDED |
| Client bricht ab | CANCELLED |
| Abo-Queue voll (Client liest zu langsam) | RESOURCE_EXHAUSTED |
| Server nicht erreichbar | UNAVAILABLE |
| unerwarteter Fehler | INTERNAL („Interner Serverfehler“, ohne Stacktrace) |

Die Umwandlung Exception → Status passiert zentral im `GrpcExceptionInterceptor`.

### Deadlines, Abbruch und Aufräumen

- **Unary:** Jeder Aufruf im Client hat eine Deadline von 5 s (`timeout=5`).
- **Abo:** optionale Deadline mit `--timeout`, sonst Abbruch mit Strg+C. In beiden Fällen ruft der Client `call.cancel()` auf.
- **Server:** Bei Abbruch oder abgelaufener Deadline ruft gRPC den Cancel-Handler auf: Abo beim `MeasurementBroadcaster` abmelden, Queue leeren, danach kein `onNext()` mehr.
- Die Anfrage wird geprüft, **bevor** das Abo angemeldet wird. Es kommen nur Messungen, die nach der Anmeldung entstehen, keine alten.
- Zugriffe auf den Response-Observer sind `synchronized` (Simulator-Thread und gRPC-Threads).
- Der Client verwendet pro Programmlauf einen Channel und schließt ihn am Ende (`with` / `async with`).

### Langsame Clients

Neue Messungen kommen pro Abo in eine **begrenzte Queue (max. 100)**. Gesendet wird nur, solange `isReady()` true ist. Ist die Queue voll, wird das Abo mit `RESOURCE_EXHAUSTED` beendet. So wächst der Speicher nie unbegrenzt.

### Abwärtskompatible Vertragsänderung

`ListAlertsResponse` wurde nachträglich um `int32 critical_count = 2` erweitert (neue Feldnummer, keine bestehende geändert). Ein Client mit den alten Stubs ohne dieses Feld funktioniert weiter, weil Protobuf unbekannte Felder ignoriert. Neue Clients zeigen „davon CRITICAL: n“ an.

## Beispiele (Python-Client)

```
> python flood_client.py stations
ST-001  Wien Reichsbruecke (Donau)  aktiv=True  ONLINE  Warnstufe=NORMAL  Grenzen 400/550 cm
ST-002  Linz (Donau)  aktiv=True  ONLINE  Warnstufe=NORMAL  Grenzen 500/650 cm
ST-003  Salzburg (Salzach)  aktiv=True  ONLINE  Warnstufe=NORMAL  Grenzen 350/500 cm
ST-004  Innsbruck (Inn)  aktiv=False  OFFLINE  Warnstufe=UNKNOWN  Grenzen 380/520 cm

> python flood_client.py stations --active false
ST-004  Innsbruck (Inn)  aktiv=False  OFFLINE  Warnstufe=UNKNOWN  Grenzen 380/520 cm

> python flood_client.py latest ST-001
ST-001  2026-12-13T18:43:02Z  Wasser 245.9 cm  Durchfluss 614.3 m3/s  Regen 3.4 mm/h  Akku 99 %  ONLINE  NORMAL

> python flood_client.py measurements ST-001 --limit 3
ST-001  2026-12-13T18:43:02Z  Wasser 245.9 cm  Durchfluss 614.3 m3/s  Regen 3.4 mm/h  Akku 99 %  ONLINE  NORMAL
ST-001  2026-12-13T18:42:52Z  Wasser 247.7 cm  Durchfluss 623.9 m3/s  Regen 3.5 mm/h  Akku 100 %  ONLINE  NORMAL
ST-001  2026-12-13T18:42:42Z  Wasser 250.0 cm  Durchfluss 633.7 m3/s  Regen 2.0 mm/h  Akku 100 %  ONLINE  NORMAL

> python flood_client.py alerts
Keine aktuellen Warnungen.
davon CRITICAL: 0
```

**Server-Streaming** (Abo mit Deadline 25 s):

```
> python flood_client.py subscribe ST-002 --timeout 25
Abo fuer ST-002 gestartet (Strg+C beendet das Abo) ...
ST-002  2026-12-13T18:43:22Z  Wasser 286.7 cm  Durchfluss 709.9 m3/s  Regen 2.3 mm/h  Akku 100 %  ONLINE  NORMAL
ST-002  2026-12-13T18:43:32Z  Wasser 285.4 cm  Durchfluss 705.8 m3/s  Regen 4.0 mm/h  Akku 100 %  ONLINE  NORMAL
Zeit abgelaufen (Deadline). Abo bzw. Anfrage beendet.
```

**Fehlerfälle:**

```
> python flood_client.py station ST-999
Fehler NOT_FOUND: Station ST-999 wurde nicht gefunden

> python flood_client.py measurements ST-001 --limit 5000
Fehler INVALID_ARGUMENT: Parameter 'limit' muss zwischen 1 und 1000 liegen

> python flood_client.py measurements ST-001 --from 2026-12-13T12:00:00Z --to 2026-12-13T10:00:00Z
Fehler INVALID_ARGUMENT: Ungueltiger Zeitraum: 'from' (2026-12-13T12:00:00Z) liegt nach 'to' (2026-12-13T10:00:00Z)
```

Weitere Befehle: `station ST-001`, `measurements ST-001 --from ... --to ... --level WARNING`, `alerts --river Donau --level CRITICAL`, `subscribe ST-001 --level WARNING`. Hilfe: `python flood_client.py -h`

## Screenshots

**Server-Start**

![Server-Start](docs/screenshots/server-start.png)

**Unary-Aufrufe**

![Unary-Aufrufe](docs/screenshots/client-unary.png)

![Historische Messungen mit Limit 5](docs/screenshots/client-measurements.png)

**Live-Abo bei starkem Regen (NORMAL → WARNING → CRITICAL), beendet mit Strg+C, danach aktuelle Alerts**

![Live-Abo](docs/screenshots/client-subscribe.png)

**Fehlerfälle**

![Fehlerfälle](docs/screenshots/client-errors.png)

**Browser auf Port 9090** (gRPC ist kein normales HTTP/1.1)

![Browser auf 9090](docs/screenshots/browser-9090.png)

**Testbericht**

![Testbericht](docs/screenshots/tests.png)

## Tests

`.\gradlew.bat clean build` – 35 Tests. Die gRPC-Tests (`FloodMonitorGrpcTest`) laufen über einen In-Process-Server mit generierten Stubs, fester Uhr und festen Testdaten.

| Gefordert | Test |
|---|---|
| alle Stationen / eine Station / unbekannte → NOT_FOUND | `listAllStations`, `getExistingStation`, `unknownStationIsNotFound` |
| neueste Messung | `latestMeasurement` |
| Zeitraum filtern / `from` nach `to` ablehnen | `filterMeasurementsByTimePeriod`, `rejectFromAfterTo` |
| `isActive` weggelassen ≠ `false` | `omittedIsActiveDiffersFromFalse` |
| NORMAL, WARNING, CRITICAL inkl. Grenzen | `WarningLevelServiceTest` |
| Standard-Limit, ungültige Limits | `defaultLimitAndInvalidLimits` |
| leere Liste | `emptyListWhenNothingMatches` |
| mehrere Messungen im Abo | `subscriptionDeliversMultipleNewMeasurements` |
| andere Stationen/Warnstufen ausgeschlossen | `subscriptionExcludesOtherStationsAndWarningLevels` |
| Abo nach Client-Abbruch entfernt | `subscriptionRemovedAfterClientCancel` |
| DEADLINE_EXCEEDED | `deadlineExceededForDelayedRequest` |
| Zeitstempel und Enums beim Mapping | `mappingPreservesTimestampAndEnums` |

## Vergleich mit REST (GK71)

| | REST (GK71) | gRPC (GK72) |
|---|---|---|
| Aufruf | URL + HTTP-Methode (`GET /api/v1/stations/ST-001`) | Methode über Stub (`GetStation`) |
| Format | JSON/XML (Text) | Protobuf (binär) |
| Vertrag | OpenAPI/Swagger, nachträglich beschrieben | `.proto`, Code wird daraus erzeugt |
| Transport | HTTP/1.1 | HTTP/2 |
| Live-Daten | Webclient fragt alle paar Sekunden neu (Polling) | Server schickt neue Messungen selbst (Streaming) |
| Fehler | HTTP-Status (400, 404, 406) | gRPC-Status (INVALID_ARGUMENT, NOT_FOUND, ...) |
| Zeitlimit | nicht eingebaut | Deadline pro Aufruf |
| Browser | direkt nutzbar | nicht direkt (bräuchte gRPC-Web + Proxy) |
| Testen per Hand | Browser, curl, Swagger UI | eigener Client |

REST ist einfacher zu testen und im Browser direkt nutzbar. gRPC ist für Live-Daten (Streaming), strenge Verträge und Programme in verschiedenen Sprachen (hier Java + Python) besser geeignet. Bei den wenigen Stationen in diesem Projekt ist kein Geschwindigkeitsunterschied spürbar.

## KI-Prompts

Verwendetes Tool: Claude (Claude Code)

| Prompt | Ergebnis |
|---|---|
| „wir setzen diese Aufgabe step by step um wie das andere Projekt GK71 was wir zuvor gemacht hatten“ (mit der Aufgabenstellung) | Plan: zuerst das Projekt für gRPC einrichten, dann die einzelnen Schritte der Angabe |
| „was macht diese Übung uberhaupt“ | Erklärung RPC und gRPC, Vergleich mit REST |
| „gibt es für diese Aufgabe kein Web Client?“ | Browser-Client nicht verlangt; Browser kann natives gRPC nicht direkt nutzen (gRPC-Web + Proxy) |
| „funktioniert jetzt die Aufgabe?“ (Screenshot Client) | Unary-Aufrufe und Live-Stream bestätigt |
| „oke schau mal mein Repo an für 7.2 und überprüfe ob ich diese Aufgabe korrekt durchgeführt und umgesetzt habe“ | Repo frisch geklont und gebaut (35/35 Tests grün), Anforderungen der Angabe abgeglichen |

## DOKU
[Fragestellungen und Reflexion](docs/Fragestellungen-Reflexion.pdf)
