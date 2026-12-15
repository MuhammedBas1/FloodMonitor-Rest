# API-Dokumentation – FloodMonitor REST API v2.0

Die interaktive OpenAPI-3-Spezifikation steht bei laufender Anwendung zusätzlich unter:
- Swagger UI: `http://localhost:8080/swagger-ui.html`
- OpenAPI JSON: `http://localhost:8080/v3/api-docs`

---

## 1. Content Negotiation & Authentifizierung

- **Formate:** Über den Header `Accept: application/json` (Standard) oder `Accept: application/xml`. Nicht unterstützte Formate liefern `406 Not Acceptable`.
- **Authentifizierung:**
  1. **JWT Bearer Token (empfohlen):** Login über `POST /api/v1/auth/login` → danach Header `Authorization: Bearer <token>`.
  2. **HTTP Basic Auth:** `Authorization: Basic <base64(user:pass)>` (z. B. `curl -u viewer:...`).
- **Fehlerantworten:** Einheitliches `ErrorResponse` (`timestamp`, `status`, `error`, `message`, `path`) in JSON oder XML.

---

## 2. Paginierung & Chronologische Sortierung

Für alle Listen-Endpunkte wurde eine **seitenbasierte Paginierung (page-based pagination)** umgesetzt, um den Datentransfer zu begrenzen und das gezielte Blättern durch große Datenbestände zu ermöglichen.

### Query-Parameter

| Parameter | Typ | Default | Gültiger Bereich | Beschreibung |
|---|---|---|---|---|
| `page` | `int` | `0` | `>= 0` | 0-basierte Seitennummer |
| `size` | `int` | `20` | `1..1000` | Maximale Anzahl Elemente pro Seite |
| `limit` | `int` | – | `1..1000` | Abwärtskompatibler Alias für `size` (Widerspruch zu `size` → `400`) |
| `sort` | `string` | `desc` (Messwerte/Alerts), `asc` (Stationen) | `asc` \| `desc` | Chronologische Sortierung nach `timestamp` (`asc` = älteste zuerst, `desc` = neueste zuerst) bzw. nach `id` bei Stationen |

### Struktur der Serverantwort (JSON)

```json
{
  "measurements": [
    {
      "id": "b1f2c9...",
      "stationId": "ST-001",
      "timestamp": "2026-05-01T16:00:00",
      "waterLevel": 420.0,
      "flowRate": 840.0,
      "rainfall": 12.4,
      "temperature": 14.8,
      "batteryLevel": 92,
      "status": "ONLINE",
      "warningLevel": "CRITICAL"
    }
  ],
  "pagination": {
    "page": 0,
    "size": 10,
    "totalElements": 47,
    "totalPages": 5,
    "sort": "desc",
    "hasNext": true,
    "hasPrevious": false,
    "first": true,
    "last": false
  }
}
```

### Struktur der Serverantwort (XML)

```xml
<measurements>
  <measurement>
    <id>b1f2c9...</id>
    <stationId>ST-001</stationId>
    <timestamp>2026-05-01T16:00:00</timestamp>
    <waterLevel>420.0</waterLevel>
    <flowRate>840.0</flowRate>
    <rainfall>12.4</rainfall>
    <temperature>14.8</temperature>
    <batteryLevel>92</batteryLevel>
    <status>ONLINE</status>
    <warningLevel>CRITICAL</warningLevel>
  </measurement>
  <pagination>
    <page>0</page>
    <size>10</size>
    <totalElements>47</totalElements>
    <totalPages>5</totalPages>
    <sort>desc</sort>
    <hasNext>true</hasNext>
    <hasPrevious>false</hasPrevious>
    <first>true</first>
    <last>false</last>
  </pagination>
</measurements>
```

---

## 3. Endpunkt-Übersicht

### Authentifizierung (`/api/v1/auth`)
- `GET /api/v1/auth/status` *(Public)* – Prüft, ob initiale Passwörter eingerichtet werden müssen.
- `POST /api/v1/auth/bootstrap` *(Public, einmalig)* – Legt Admin- und Viewer-Passwort fest, wenn keine Umgebungsvariablen konfiguriert sind.
- `POST /api/v1/auth/login` *(Public)* – Authentifiziert Benutzer und liefert `{ token, tokenType, expiresInSeconds, username, role }`.
- `GET /api/v1/auth/me` *(VIEWER, ADMIN)* – Gibt angemeldeten Benutzer und Rolle zurück.

### Messstationen (`/api/v1/stations`)
- `GET /api/v1/stations` *(VIEWER: aktive; ADMIN: alle)*
  - Filter: `river`, `isActive` (`false` nur ADMIN), `warningLevel`
  - Paginierung/Sortierung: `page`, `size`, `limit`, `sort` (`asc` | `desc`)
- `GET /api/v1/stations/{stationId}` *(VIEWER: aktive; ADMIN: alle)*
- `POST /api/v1/stations` *(nur ADMIN)* – Legt neue Station an (`201 Created`, `Location`-Header, `409 Conflict` bei doppelter ID, `400` bei ungültigen Schwellwerten).
- `PATCH /api/v1/stations/{stationId}` *(nur ADMIN)* – Teilupdate von Schwellwerten, Metadaten, `isActive`, `stationUrl`; synchronisiert Änderungen an verbundene Stations-Prozesse.
- `DELETE /api/v1/stations/{stationId}` *(nur ADMIN)* – Löscht Station und deren Messwerte (`204 No Content`).

### Messwerte (`/api/v1/stations/{stationId}/measurements`)
- `GET /api/v1/stations/{stationId}/measurements/latest` *(VIEWER: aktive; ADMIN: alle)*
- `GET /api/v1/stations/{stationId}/measurements` *(VIEWER: aktive; ADMIN: alle)*
  - Filter: `from`, `to` (ISO-8601), `warningLevel`
  - Paginierung/Sortierung: `page`, `size`, `limit`, `sort` (`asc` | `desc`)

### Warnungen & Statistiken
- `GET /api/v1/alerts` *(VIEWER: aktive; ADMIN: alle)*
  - Filter: `warningLevel`, `river`; Paginierung: `page`, `size`, `limit`, `sort`
- `GET /api/v1/statistics` *(VIEWER: aktive; ADMIN: alle)*
- `GET /api/v1/stations/{stationId}/statistics` *(VIEWER: aktive; ADMIN: alle)*

### Zentrale & Audit (nur ADMIN)
- `GET /api/v1/central/overview` *(nur ADMIN)* – Aggregierte Übersicht aller angebundenen Messstations-Prozesse (`CentralOverview`).
- `POST /api/v1/central/poll` *(nur ADMIN)* – Löst sofortiges Polling aller Stations-Prozesse aus.
- `GET /api/v1/admin/audit` *(nur ADMIN)* – Protokoll sicherheitsrelevanter Admin-Aktionen.

### Interne Stations-Prozess-API (`/station/**`, nur im Modus `station`)
Geschützt durch Header `X-Station-Token`:
- `GET /station/info` – Metadaten dieser einzelnen Messstation.
- `GET /station/measurements/latest` – Aktuellster Messwert dieser Station.
- `GET /station/measurements?since=...&limit=...` – Messwerte seit Zeitstempel `since`.
- `PATCH /station/config` – Übernahme aktualisierter Schwellwerte / `isActive` von der Zentrale.

---

## 4. HTTP-Statuscodes

| Statuscode | Bedeutung |
|---|---|
| `200 OK` | Anfrage erfolgreich |
| `201 Created` | Station angelegt oder Ersteinrichtung erfolgreich |
| `204 No Content` | Station gelöscht |
| `400 Bad Request` | Ungültiger Zeitraum, `from > to`, ungültiges `page`/`size`/`limit`/`sort`, ungültige Schwellwerte oder nicht freigegebene `stationUrl` |
| `401 Unauthorized` | Fehlende oder ungültige Authentifizierung (JWT, Basic Auth oder `X-Station-Token`) |
| `403 Forbidden` | Authentifiziert, aber Rolle (`VIEWER`) besitzt keine Berechtigung |
| `404 Not Found` | Station oder Messwert nicht gefunden |
| `406 Not Acceptable` | `Accept`-Header wird nicht unterstützt |
| `409 Conflict` | Doppelte Stations-ID oder Bootstrap bereits abgeschlossen |
| `415 Unsupported Media Type` | Nicht unterstützter `Content-Type` |
| `500 Internal Server Error` | Unerwarteter Serverfehler (ohne Stacktrace) |
