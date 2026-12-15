# Sicherheitskonzept – Hochwasser-Frühwarnsystem (FloodMonitor)

## 1. Zielsetzung & Schutzbedarf

Das Hochwasser-Frühwarnsystem verarbeitet zeitkritische Umwelt- und Pegeldaten, auf deren Basis Warnmeldungen (`WARNING`, `CRITICAL`) ausgelöst werden. Fehlerhafte oder manipulierte Schwellwerte, deaktivierte Messstationen oder gefälschte Messwerte können Fehlalarme oder ausgebliebene Hochwasserwarnungen verursachen.

**Schutzziele (CIA-Triade):**
- **Integrität (hoch):** Messwerte, Schwellwerte (`warningWaterLevel`, `criticalWaterLevel`) und Stationsstatus (`isActive`) dürfen ausschließlich durch autorisierte Administratoren bzw. authentifizierte Messstationen verändert werden. Die Warnstufe wird ausschließlich serverseitig in der Zentrale berechnet.
- **Verfügbarkeit (hoch):** Durch Paginierung (`page`, `size`, Maximum `1000`) wird verhindert, dass Clients durch unbegrenzte Abfragen große Datenmengen anfordern und Speicher oder Bandbreite überlasten (Schutz vor Denial-of-Service / Data-Transfer-Spikes). Ausfälle einzelner Messstations-Prozesse isolieren sich und beeinträchtigen nicht die übrigen Stationen.
- **Vertraulichkeit (mittel bis hoch):** Interne Infrastruktur- und Betriebsdaten (interne Prozess-URLs, Polling-Fehler, inaktive/Wartungsstationen, Audit-Protokolle) werden gegenüber normalen Lesern (`VIEWER`) verborgen.

---

## 2. System- & Sicherheitszonen-Skizze

```text
+-------------------------------------------------------------------------+
|  Externe Clients (Browser Webclient / CLI / Drittsysteme)               |
|  - Authentifizierung: JWT Bearer Token (Memory-only) oder HTTP Basic    |
+------------------------------------+------------------------------------+
                                     | HTTPS (Produktion) / HTTP (Labor)
                                     | Header: Authorization: Bearer <JWT>
                                     v
+-------------------------------------------------------------------------+
|  DMZ / Zentrale (Port 8080, Spring Security FilterChain #2)             |
|  +-------------------------------------------------------------------+  |
|  | JwtAuthenticationFilter + HTTP Basic + BCrypt UserAccountStore    |  |
|  | RBAC-Durchsetzung:                                                |  |
|  |   - Public:  /, /index.html, /swagger-ui/**, /api/v1/auth/login   |  |
|  |   - VIEWER:  GET aktive Stationen, Messwerte, Alerts, Statistik   |  |
|  |   - ADMIN:   POST/PATCH/DELETE Stationen, /central/**, /admin/**  |  |
|  +-------------------------------------------------------------------+  |
|  | AuditLogService | SSRF Host-Allowlist | Serverseitige Warnstufe   |  |
|  +-------------------------------------------------------------------+  |
+------------------+-------------------+-------------------+--------------+
                   |                   |                   |
                   | Internes Netz (Header: X-Station-Token, Constant-Time)
                   v                   v                   v
        +-------------------+ +-------------------+ +-------------------+
        | Station ST-001    | | Station ST-002    | | Station ST-003    |
        | Prozess Port 8081 | | Prozess Port 8082 | | Prozess Port 8083 |
        | SecurityFilter #1 | | SecurityFilter #1 | | SecurityFilter #1 |
        | /station/**       | | /station/**       | | /station/**       |
        +-------------------+ +-------------------+ +-------------------+
```

```mermaid
flowchart LR
    Viewer[Rolle VIEWER\nWebclient / Leser] -->|JWT / Basic Auth\nNur GET aktive Daten| Central[Zentrale :8080\nSpring Security RBAC]
    Admin[Rolle ADMIN\nBetrieb / Leitstand] -->|JWT / Basic Auth\nGET + POST/PATCH/DELETE + Audit| Central
    Central -->|X-Station-Token\nGET /station/* & PATCH /station/config| S1[Messstation 1 :8081]
    Central -->|X-Station-Token| S2[Messstation 2 :8082]
    Central -->|X-Station-Token| S3[Messstation 3 :8083]
    Central -->|X-Station-Token| S4[Messstation 4 :8084]
```

---

## 3. Rollenmodell & Annahmen (`VIEWER` vs. `ADMIN`)

### Getroffene fachliche Annahmen
1. **`VIEWER` (Öffentlichkeit / Einsatzbeobachter / Read-Only-Clients):**
   - Benötigt Zugriff auf aktuelle und historische Messdaten, Warnmeldungen und Statistiken **aktiver** Messstationen.
   - Darf **keine** inaktiven oder in Wartung/Aufbau befindlichen Messstationen einsehen (Schutz vor Fehlinterpretationen unkalibrierter Sensoren).
   - Darf **keine** internen Infrastrukturdaten (interne Prozess-URLs `stationUrl`, `pollingStatus`, `lastPolledAt`) sehen, um Angriffsflächen der internen Netzwerktopologie nicht preiszugeben (Information Disclosure).
   - Darf **keine** schreibenden oder systemsteuernden Endpunkte (`POST`, `PATCH`, `DELETE`, manuelles Polling, Audit-Log) ausführen.

2. **`ADMIN` (Systemadministrator / Leitstellenbetrieb):**
   - Besitzt vollen Lesezugriff auf **alle** Stationen (aktiv und inaktiv) inklusive interner Polling- und Verbindungsmetadaten.
   - Kann neue Messstationen registrieren (`POST`), Schwellwerte und Aktivstatus anpassen (`PATCH`, inkl. Synchronisation an den jeweiligen Stations-Prozess) und Stationen entfernen (`DELETE`).
   - Kann die aggregierte Prozess-Übersicht der Zentrale abrufen (`GET /api/v1/central/overview`), sofortige Abfragen auslösen (`POST /api/v1/central/poll`) und das Sicherheits-Audit-Log einsehen (`GET /api/v1/admin/audit`).

### Berechtigungsmatrix (REST-Endpunkte)

| Methode | Endpunkt | Unauthentifiziert | `VIEWER` | `ADMIN` | Hinweis / Datenfilterung |
|---|---|---|---|---|---|
| `GET` | `/`, `/index.html`, `/swagger-ui.html` | Erlaubt | Erlaubt | Erlaubt | Öffentliche UI & API-Doku |
| `GET` | `/api/v1/auth/status` | Erlaubt | Erlaubt | Erlaubt | Prüft Ersteinrichtungs-Status |
| `POST` | `/api/v1/auth/bootstrap` | Erlaubt (1x) | – | – | Einmalige Passwort-Einrichtung, wenn keine Env-Vars gesetzt; danach `409 Conflict` |
| `POST` | `/api/v1/auth/login` | Erlaubt | Erlaubt | Erlaubt | Stellt signiertes HS256-JWT aus |
| `GET` | `/api/v1/auth/me` | `401` | Erlaubt | Erlaubt | Eigener Benutzername & Rolle |
| `GET` | `/api/v1/stations` | `401` | Aktive Stationen (bereinigt) | Alle Stationen (vollständig) | `isActive=false` als `VIEWER` → `403` |
| `GET` | `/api/v1/stations/{id}` | `401` | Nur aktive Stationen (bereinigt) | Alle Stationen | Inaktive Station als `VIEWER` → `403` |
| `GET` | `/api/v1/stations/{id}/measurements` | `401` | Nur aktive Stationen | Alle Stationen | Paginiert & sortiert |
| `GET` | `/api/v1/stations/{id}/measurements/latest` | `401` | Nur aktive Stationen | Alle Stationen | Inaktive Station als `VIEWER` → `403` |
| `GET` | `/api/v1/alerts` | `401` | Nur aktive Stationen | Alle Stationen | Paginiert & sortiert |
| `GET` | `/api/v1/statistics` | `401` | Nur aktive Stationen | Alle Stationen | Globale Statistik |
| `GET` | `/api/v1/stations/{id}/statistics` | `401` | Nur aktive Stationen | Alle Stationen | Inaktive Station als `VIEWER` → `403` |
| `POST` | `/api/v1/stations` | `401` | `403 Forbidden` | Erlaubt (`201`) | Audit-geloggt, Schwellwert-Validierung |
| `PATCH` | `/api/v1/stations/{id}` | `401` | `403 Forbidden` | Erlaubt (`200`) | Audit-geloggt, Sync an Stations-Prozess |
| `DELETE` | `/api/v1/stations/{id}` | `401` | `403 Forbidden` | Erlaubt (`204`) | Audit-geloggt |
| `GET` | `/api/v1/central/overview` | `401` | `403 Forbidden` | Erlaubt (`200`) | Interne Prozess-URLs & Polling-Status |
| `POST` | `/api/v1/central/poll` | `401` | `403 Forbidden` | Erlaubt (`200`) | Audit-geloggt |
| `GET` | `/api/v1/admin/audit` | `401` | `403 Forbidden` | Erlaubt (`200`) | Sicherheits-Audit-Trail |
| `GET`/`PATCH` | `/station/**` (Stations-Prozesse) | `401` | `401` | `401` | Nur Zentrale mit `X-Station-Token` |

---

## 4. Bedrohungsanalyse (OWASP API Security) & Gegenmaßnahmen

| Bedrohung | Risiko | Implementierte Schutzmaßnahme |
|---|---|---|
| **API1: Broken Object Level Authorization** | Viewer greift direkt auf inaktive Wartungsstation (`ST-005`) zu | Explizite Rollenprüfung in `StationService`, `MeasurementService` und `StatisticsService` (`403 Forbidden`) |
| **API2: Broken Authentication** | Klartext-Passwörter im Code, schwache Token-Prüfung | Keine fest einkodierten Passwörter; Konfiguration über Umgebungsvariablen (`.env.example`) oder einmaligen Bootstrap; **BCrypt**-Passwort-Hashing; zustandsloses **HS256-JWT** mit Ablaufzeit und Constant-Time-Signaturprüfung (`MessageDigest.isEqual`) |
| **API3: Excessive Data Exposure** | Interne Prozess-URLs (`stationUrl`, `pollingStatus`) leaken an Viewer | Projektionsmethode `Station.copyForViewer()` entfernt alle internen Betriebsfelder vor der Serialisierung |
| **API4: Unrestricted Resource Consumption** | Massenabfragen ohne Größenlimit überlasten Server/Netzwerk | Seitenbasierte Paginierung (`page`, `size`, hartes Maximum `1000`), Validierung ungültiger Werte (`400 Bad Request`) |
| **API5: Broken Function Level Authorization** | Viewer ruft `POST`/`PATCH`/`DELETE /api/v1/stations` oder `/api/v1/central/**` auf | Zentrale `SecurityFilterChain` in `SecurityConfig` sperrt alle Admin-Routen serverseitig (`hasRole("ADMIN")`) |
| **API7: Server-Side Request Forgery (SSRF)** | Admin trägt Cloud-Metadata- oder interne fremde URL als `stationUrl` ein | Strikte Schema- (`http`/`https`) und Host-Allowlist (`central.allowed-station-hosts`) in `RequestUtils.validateStationUrl(...)` |
| **Cross-Site Scripting (XSS) & Token-Diebstahl** | Manipulierte Stationsnamen im Webclient oder Auslesen aus `localStorage` | Webclient hält JWT **ausschließlich im JavaScript-Arbeitsspeicher** (kein `localStorage`/`sessionStorage`) und rendert alle API-Daten über sicheres `.text(...)` statt `innerHTML` |
| **Unbefugter Zugriff auf Stations-Prozesse** | Direkte Manipulation eines einzelnen Stations-Prozesses (Port 8081–8084) | Dedizierte `SecurityFilterChain` (`Order(1)`) mit `StationTokenAuthFilter` und Constant-Time-Prüfung des Shared-Secret-Headers `X-Station-Token` |
| **Information Leakage bei Fehlern** | Stacktraces verraten interne Klassen & Bibliotheken | `GlobalExceptionHandler` und `RestSecurityExceptionHandler` liefern ausschließlich strukturierte `ErrorResponse`-Objekte (JSON/XML) ohne Stacktraces |

---

## 5. Betriebliche Empfehlungen für Produktion

- **Transportverschlüsselung (TLS 1.3):** Vor der Zentrale und zwischen Zentrale und Messstationen im Produktivbetrieb zwingend HTTPS / mTLS über einen Reverse Proxy (z. B. Nginx/Envoy) einsetzen.
- **Geheimnisverwaltung:** `FLOODMONITOR_ADMIN_PASSWORD`, `FLOODMONITOR_VIEWER_PASSWORD`, `FLOODMONITOR_JWT_SECRET` (mind. 256 Bit) und `FLOODMONITOR_STATION_TOKEN` ausschließlich über einen Secret-Manager oder Umgebungsvariablen einspeisen – niemals ins Git-Repository committen.
- **Audit & Monitoring:** Die Einträge aus `AuditLogService` sollten produktiv an ein zentrales SIEM / strukturiertes Log-System weitergeleitet werden.
