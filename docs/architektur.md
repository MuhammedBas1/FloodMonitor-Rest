# Architektur- und Datenmodellbeschreibung (DEZSYS EK7.1)

## 1. Verteilte Multi-Prozess-Architektur

Das Hochwasser-Frühwarnsystem wurde von einem monolithischen Einzelprozess in eine **verteilte Architektur mit mindestens 3 (hier 4) unabhängigen Messstations-Prozessen** und einer **Zentrale** aufgeteilt. Alle Prozesse teilen dieselbe Spring-Boot-Codebasis und werden über Spring-Profile (`station,station1..4` bzw. `central`) gestartet.

```text
+--------------------+   +--------------------+   +--------------------+   +--------------------+
| Station-Prozess 1  |   | Station-Prozess 2  |   | Station-Prozess 3  |   | Station-Prozess 4  |
| ST-001 (Vienna)    |   | ST-002 (Linz)      |   | ST-003 (Salzburg)  |   | ST-004 (Graz)      |
| Port: 8081         |   | Port: 8082         |   | Port: 8083         |   | Port: 8084         |
| StationNodeService |   | StationNodeService |   | StationNodeService |   | StationNodeService |
+---------+----------+   +---------+----------+   +---------+----------+   +---------+----------+
          |                        |                        |                        |
          +------------------------+-----------+------------+------------------------+
                                               |
                     Regelmaessiges HTTP-Polling (CentralPollingService, alle 5s)
                     GET /station/info & GET /station/measurements?since=...
                     Header: X-Station-Token
                                               v
                      +-------------------------------------------------+
                      | Zentrale-Prozess (Port 8080, Profile: central)  |
                      | - CentralPollingService                         |
                      | - WarningLevelCalculator (autoritativ!)         |
                      | - StationRepository & MeasurementRepository     |
                      | - Aggregierte Datenstruktur: CentralOverview    |
                      | - Spring Security (JWT + Basic, VIEWER / ADMIN) |
                      | - REST API /api/v1/** (JSON & XML, Paginiert)   |
                      | - Webclient (src/main/resources/static/index)   |
                      +-------------------------------------------------+
```

### Betriebsmodi (`floodmonitor.mode`)
1. **`station`** (`--spring.profiles.active=station,station1` usw.):
   - Aktiviert `StationNodeService` und `StationNodeController` (`/station/**`).
   - Simuliert ausschließlich Messwerte für die eigene konfigurierte Station im konfigurierbaren Intervall (`simulation.interval`).
   - Speichert lokale Historie (Ringpuffer bis 5.000 Messwerte) und nimmt Konfigurationsänderungen über `PATCH /station/config` entgegen.
2. **`central`** (`--spring.profiles.active=central`):
   - Deaktiviert die lokale Simulation (`simulation.enabled=false`).
   - Aktiviert `CentralPollingService` (`central.polling.enabled=true`), der alle konfigurierten Messstations-Prozesse (`central.stations[0..n]`) periodisch per `RestClient` abfragt.
   - Führt die Werte aller Einzelstationen in der gemeinsamen Datenstruktur (`CentralOverview`, `StationRepository`, `MeasurementRepository`) zusammen.
   - Berechnet Warnstufen (`NORMAL`, `WARNING`, `CRITICAL`, `UNKNOWN`) autoritativ serverseitig neu und dedupliziert Messwerte über ihre `id` (`saveIfAbsent`).
   - Behandelt nicht erreichbare Stationen fehlertolerant (`pollingStatus=OFFLINE`, Fehlerzähler wird inkrementiert, restliche Stationen laufen normal weiter).
3. **`standalone`** (Standard für einfache Einzelprozess-Tests):
   - Lokale Simulation via `SimulationService` mit 5 vorbelegten Stationen (`ST-001` bis `ST-005`, wobei `ST-005` inaktiv ist).

---

## 2. Schichtenmodell

| Paket | Verantwortung |
|---|---|
| `station` | Eigenständiger Messstations-Prozess (`StationNodeProperties`, `StationNodeService`, `StationNodeController`) |
| `central` | Polling-Scheduler, HTTP-Client und aggregierte Datenstruktur (`CentralProperties`, `CentralPollingService`, `CentralOverview`, `StationPollingState`, `CentralController`) |
| `security` | Authentifizierung, HS256-JWT, BCrypt-Benutzerverwaltung, Station-Token-Filter, RBAC-Fehlerbehandlung und Audit-Logging |
| `model` | Domänenklassen (`Station`, `Location`, `Measurement`, `Statistics`, `PaginationMetadata`, `SortDirection`, `StationList`, `MeasurementList`, `ErrorResponse`) |
| `repository` | Thread-sichere In-Memory-Datenhaltung (`ConcurrentHashMap`, `CopyOnWriteArrayList`) inkl. Deduplizierung |
| `service` | Geschäftslogik, Validierung, Paginierung/Sortierung, Warnstufenberechnung, rollenabhängige Projektion |
| `controller` | Dünne HTTP-Endpunkte mit Content Negotiation (`JSON`/`XML`) und OpenAPI-Annotationen |
| `exception` | Zentrales `@RestControllerAdvice` (`GlobalExceptionHandler`) ohne Stacktraces |
| `static/index.html` | HTML/CSS/jQuery-Webclient mit Login, Paginierung, Sortierung, JSON/XML-Umschaltung und Admin-Dashboard |

---

## 3. Datenmodell

### `Station`
| Feld | Typ | Beschreibung | Sichtbarkeit |
|---|---|---|---|
| `id` | `String` | Eindeutige Kennung (z. B. `ST-001`) | VIEWER, ADMIN |
| `name` | `String` | Bezeichnung (z. B. `Station Vienna`) | VIEWER, ADMIN |
| `river` | `String` | Flussname (z. B. `Donau`) | VIEWER, ADMIN |
| `location` | `Location` | Geografische Koordinaten (`latitude`, `longitude`) | VIEWER, ADMIN |
| `normalWaterLevel` | `double` | Normalpegel (cm) | VIEWER, ADMIN |
| `warningWaterLevel` | `double` | Warnschwelle (cm) | VIEWER, ADMIN |
| `criticalWaterLevel` | `double` | Kritische Schwelle (cm) | VIEWER, ADMIN |
| `isActive` | `boolean` | Aktivstatus der Station | VIEWER, ADMIN |
| `stationUrl` | `String` | Interne Prozess-URL (z. B. `http://localhost:8081`) | **nur ADMIN** |
| `pollingStatus` | `String` | `ONLINE`, `OFFLINE`, `PENDING`, `LOCAL_ONLINE` | **nur ADMIN** |
| `lastPolledAt` | `LocalDateTime` | Letzter Abfragezeitpunkt | **nur ADMIN** |

### `Measurement`
`id`, `stationId`, `timestamp` (ISO-8601 `LocalDateTime`), `waterLevel` (cm), `flowRate` (m³/s), `rainfall` (mm/h), `temperature` (°C), `batteryLevel` (0–100 %), `status` (`ONLINE`/`MAINTENANCE`/`OFFLINE`), `warningLevel` (`NORMAL`/`WARNING`/`CRITICAL`/`UNKNOWN`).

### `CentralOverview` (Aggregierte Zentrale-Datenstruktur)
Kapselt den zusammengeführten Gesamtzustand aller Einzelstationen:
- `generatedAt`, `mode`
- `totalStations`, `onlineStations`, `offlineStations`, `warningStations`, `criticalStations`
- `stations`: Liste von `StationPollingState` (enthält pro Station Metadaten, `stationUrl`, `pollingStatus`, `lastPolledAt`, `lastSuccessfulSyncAt`, `totalMeasurementsCollected`, `consecutiveFailures`, `lastError` sowie `latestMeasurement`).

### `PaginationMetadata`
Wird in `MeasurementList` und `StationList` sowohl in JSON als auch in XML mitgeliefert:
- `page` (0-basierte Seitennummer)
- `size` (angeforderte Seitengröße)
- `totalElements` (Gesamtanzahl passender Datensätze)
- `totalPages` (Gesamtanzahl Seiten)
- `sort` (`asc` oder `desc`)
- `hasNext`, `hasPrevious`, `first`, `last` (Navigationsflags für Clients)
