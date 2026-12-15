# DEZSYS_EK71_FLOODMONITOR_REST

Verteiltes Hochwasser-Frühwarnsystem mit getrennten Messstations-Prozessen, zentraler Aggregator-Instanz, REST-Schnittstelle (JSON & XML), seitenbasierter Paginierung & Sortierung, rollenbasierter Zugriffskontrolle (`VIEWER` / `ADMIN`) und Webclient.

---

## Dokumentation im Repository

- **Architektur & Datenmodell:** [`docs/architektur.md`](docs/architektur.md)
- **Sicherheitskonzept (inkl. Skizze & Rollenmatrix):** [`docs/sicherheitskonzept.md`](docs/sicherheitskonzept.md)
- **API- & Paginierungs-Dokumentation:** [`docs/api-dokumentation.md`](docs/api-dokumentation.md)
- **Fragestellungen:** [`docs/fragestellungen.md`](docs/fragestellungen.md)
- **Protokoll & Reflexion:** [`docs/protokoll.md`](docs/protokoll.md)
- **Konfigurationsbeispiele (ohne geheime Zugangsdaten):** [`.env.example`](.env.example), [`src/main/resources/application-example.properties`](src/main/resources/application-example.properties)

---

## Startanleitung

Voraussetzungen: **JDK 21**, Gradle Wrapper (`./gradlew`).

### Option A: Verteilter Multi-Prozess-Betrieb (4 Messstationen + 1 Zentrale)

1. Optional Zugangsdaten vorbereiten (keine Passwörter im Repository):
   ```bash
   cp .env.example .env
   # Passwoerter fuer FLOODMONITOR_ADMIN_PASSWORD und FLOODMONITOR_VIEWER_PASSWORD in .env eintragen
   ```
   *(Ohne `.env` zeigt der Webclient beim Erststart automatisch ein einmaliges Ersteinrichtungs-Formular an.)*

2. Alle 5 getrennten JVM-Prozesse per Skript starten:
   ```bash
   chmod +x scripts/start-distributed.sh scripts/stop-distributed.sh
   ./scripts/start-distributed.sh
   ```
   *(Windows PowerShell: `.\scripts\start-distributed.ps1`)*

   Alternativ manuell in separaten Terminals (jeweils mit gesetztem `FLOODMONITOR_STATION_TOKEN`):
   ```bash
   ./gradlew bootRun --args='--spring.profiles.active=station,station1'  # Port 8081 (ST-001 Vienna / Donau)
   ./gradlew bootRun --args='--spring.profiles.active=station,station2'  # Port 8082 (ST-002 Linz / Donau)
   ./gradlew bootRun --args='--spring.profiles.active=station,station3'  # Port 8083 (ST-003 Salzburg / Salzach)
   ./gradlew bootRun --args='--spring.profiles.active=station,station4'  # Port 8084 (ST-004 Graz / Mur)
   ./gradlew bootRun --args='--spring.profiles.active=central'           # Port 8080 (Zentrale + Webclient)
   ```

3. Stoppen aller Prozesse:
   ```bash
   ./scripts/stop-distributed.sh
   ```

### Option B: Standalone-Modus (Einzelprozess mit lokaler Simulation)
```bash
./gradlew bootRun
```

### URLs
- **Webclient:** `http://localhost:8080`
- **Swagger UI / OpenAPI:** `http://localhost:8080/swagger-ui.html`
- **OpenAPI JSON:** `http://localhost:8080/v3/api-docs`

---

## Architektur & Datenmodell (Kurzüberblick)

- **Messstations-Prozesse (`station`):** Jeder Prozess betreibt genau eine Station (`StationNodeService` + `StationNodeController` unter `/station/**`), simuliert kontinuierliche Messwerte und schützt seine Endpunkte per `X-Station-Token`.
- **Zentrale (`central`):** `CentralPollingService` fragt die Stationen periodisch (`central.polling.interval`, Default `5000 ms`) ab, berechnet die Warnstufe autoritativ serverseitig (`WarningLevelCalculator`), speichert Messwerte dedupliziert und führt alle Stationen in `CentralOverview` zusammen.
- **Datenmodell:** `Station` (inkl. `Location` und Admin-Metadaten), `Measurement`, `Statistics`, `PaginationMetadata`, `CentralOverview`, `AuditEntry`, Enums `WarningLevel` (`NORMAL`, `WARNING`, `CRITICAL`, `UNKNOWN`) und `StationStatus` (`ONLINE`, `MAINTENANCE`, `OFFLINE`).

### Simulationsregeln
- Nur aktive Stationen erzeugen Messwerte.
- Wasserstand basiert auf dem Vormesswert (Drift ±), steigt tendenziell mit Niederschlag und ist nie negativ.
- Durchfluss korreliert mit dem Wasserstand; Akkustand liegt zwischen 0 und 100 %; Akku < 10 % → Status `MAINTENANCE`.
- Warnstufe wird stets serverseitig berechnet: `< warningWaterLevel` = `NORMAL`, `>= warningWaterLevel` = `WARNING`, `>= criticalWaterLevel` = `CRITICAL`, ungültig/fehlend = `UNKNOWN`.

---

## Paginierung, Sortierung & Sicherheit (RBAC)

- **Seitenbasierte Paginierung:** `page` (0-basiert, Default `0`), `size` (`1..1000`, Default `20`, Alias `limit`), `sort` (`asc` | `desc`). Jede Listen-Antwort enthält `pagination` (`page`, `size`, `totalElements`, `totalPages`, `sort`, `hasNext`, `hasPrevious`, `first`, `last`) in JSON und XML.
- **Rollen (`VIEWER` vs. `ADMIN`):**
  - **`VIEWER`**: Lesezugriff auf aktive Stationen (ohne interne `stationUrl`/`pollingStatus`), deren Messwerte, Warnungen und Statistiken. Zugriff auf inaktive Stationen oder Admin-Endpunkte → `403 Forbidden`.
  - **`ADMIN`**: Vollzugriff auf alle Stationen (inkl. inaktiver), Verwaltung via `POST`/`PATCH`/`DELETE /api/v1/stations`, Zentrale-Übersicht (`/api/v1/central/overview`), manuelles Polling (`/api/v1/central/poll`) und Sicherheits-Audit-Log (`/api/v1/admin/audit`).

### Beispiele (JSON & XML)

```bash
# 1. Login als Viewer -> JWT erhalten
TOKEN=$(curl -s -X POST http://localhost:8080/api/v1/auth/login \
  -H "Content-Type: application/json" \
  -d '{"username":"viewer","password":"<VIEWER_PASSWORT>"}' | jq -r .token)

# 2. Paginierte Messwerte (JSON, Seite 0, 10 Eintraege, chronologisch aufsteigend)
curl -H "Authorization: Bearer $TOKEN" -H "Accept: application/json" \
  "http://localhost:8080/api/v1/stations/ST-001/measurements?page=0&size=10&sort=asc"

# 3. Paginierte Messwerte (XML, neueste zuerst)
curl -H "Authorization: Bearer $TOKEN" -H "Accept: application/xml" \
  "http://localhost:8080/api/v1/stations/ST-001/measurements?page=0&size=10&sort=desc"

# 4. Admin: Schwellwerte und Aktivstatus einer Station anpassen (PATCH)
curl -X PATCH -u admin:<ADMIN_PASSWORT> \
  -H "Content-Type: application/json" \
  -d '{"warningWaterLevel": 310.0, "criticalWaterLevel": 410.0, "isActive": true}' \
  "http://localhost:8080/api/v1/stations/ST-001"

# 5. Admin: Aggregierte Uebersicht aller Messstations-Prozesse (XML)
curl -u admin:<ADMIN_PASSWORT> -H "Accept: application/xml" \
  "http://localhost:8080/api/v1/central/overview"
```

---

## Automatisierte Tests

```bash
./gradlew test
```

Enthaltene Testsuiten (`src/test/java/com/example/floodmonitor/`):
- `FloodMonitorTests`: JSON/XML Content Negotiation, Filterung, Warnstufen, Fehlercodes (`400`, `404`, `406`), seitenbasierte Paginierung, `asc`/`desc`-Sortierung (JSON & XML), Alerts-Paginierung.
- `SecurityRbacTests`: `401` (JSON & XML), JWT-Login, HTTP Basic Auth, `VIEWER`-Einschränkungen (`403` auf inaktive Stationen & Admin-Routen), `ADMIN`-CRUD (`201`, `200`, `204`, `409`, `400`), SSRF-Host-Allowlist, Audit-Log.
- `DistributedArchitectureTests`: Polling von 3 unabhängigen Messstations-Prozessen via `MockRestServiceServer`, `X-Station-Token`, serverseitige Warnstufen-Neuberechnung, Deduplizierung, Offline-Resilienz, Aggregation in `CentralOverview`.
- `StationNodeTests`: Eigenständiger Stations-Prozess (`/station/info`, `/station/measurements`, `/station/config`) inkl. `X-Station-Token`-Prüfung.

---

## Webclient

![Webclient Übersicht](docs/screenshots/webclient-overview.png)

Der Webclient (`src/main/resources/static/index.html`) unterstützt:
- Ersteinrichtung & JWT-Anmeldung (`VIEWER` / `ADMIN`, Token nur im Arbeitsspeicher),
- Stationsauswahl, JSON/XML-Umschaltung, Zeitraum- und Warnstufenfilter,
- Chronologische Sortierung (`DESC` / `ASC`) und Seitennavigation (`« Erste`, `‹ Zurück`, `Weiter ›`, `Letzte »`),
- Admin-Bereich mit Zentrale-Übersicht, manuellem Polling, Stations-Verwaltung (`POST`/`PATCH`/`DELETE`) und Audit-Log.

---

## Reflexion

Eine ausführliche Reflexion zu aufgetretenen Problemen (u. a. Jackson-`isActive`-Mapping, Polling-Deduplizierung, XML-Fehlerantworten in Spring Security, XSS-Härtung im Webclient und Fehlertoleranz bei Prozessausfällen) befindet sich in [`docs/protokoll.md`](docs/protokoll.md).