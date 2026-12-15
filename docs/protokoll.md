# Protokoll & Reflexion – DEZSYS EK7.1 FloodMonitor REST

## 1. Umgesetzte Erweiterungen (EK7.1)

1. **Aufteilung in verteilte Prozesse:**
   - Einführung von Spring-Profilen (`station,station1..4` auf Ports 8081–8084 und `central` auf Port 8080).
   - Jeder Messstations-Prozess simuliert autonom eigene Messwerte (`StationNodeService`) und bietet eine interne REST-Schnittstelle (`/station/**`).
   - Die Zentrale (`CentralPollingService`) fragt periodisch alle Stationen per `RestClient` ab, berechnet die Warnstufe autoritativ neu und aggregiert die Werte in `CentralOverview`, `StationRepository` und `MeasurementRepository`.

2. **Paginierung & Chronologische Sortierung:**
   - Einführung seitenbasierter Paginierung (`page`, `size`, abwärtskompatibler Alias `limit`) mit einheitlichem `PaginationMetadata`-Objekt in JSON und XML.
   - Unterstützung aufsteigender (`sort=asc`) und absteigender (`sort=desc`) chronologischer Sortierung.
   - Erweiterung des Webclients um Seitennavigation (`« Erste`, `‹ Zurück`, `Weiter ›`, `Letzte »`), Seitengröße und Sortierauswahl (sowohl für JSON als auch für XML).

3. **Sicherheitskonzept & RBAC (`VIEWER` / `ADMIN`):**
   - Erstellung des Sicherheitskonzepts (`docs/sicherheitskonzept.md`) inklusive Bedrohungsanalyse und Rollenmatrix.
   - Implementierung mit Spring Security: zustandslose HS256-JWT-Authentifizierung + HTTP Basic Auth, BCrypt-Hashing, Konfigurierbarkeit über Umgebungsvariablen ohne fest einkodierte Passwörter, einmaliger Bootstrap-Mechanismus für lokale Erststarts.
   - Strikte Trennung der Rollen `VIEWER` (nur aktive Stationen, keine internen Prozess-URLs, nur Lesezugriffe) und `ADMIN` (alle Stationen, `POST`/`PATCH`/`DELETE`, Zentrale-Übersicht, manuelles Polling, Audit-Log).
   - Absicherung der internen Stations-Kommunikation via `X-Station-Token` und Host-Allowlist gegen SSRF.

---

## 2. Reflexion über aufgetretene Probleme & Lösungen

- **Jackson-Serialisierung von `boolean isActive`:**
  In Java-Beans mit dem Feldnamen `isActive` und dem Getter `isActive()` serialisiert Jackson das Attribut standardmäßig als `"active"` statt `"isActive"`, was im Webclient zu falschen Aktivstatus-Anzeigen führte. Durch explizites `@JsonProperty("isActive")` an Feld, Getter und Setter liefern JSON und XML nun konsistent `isActive`.
- **Doppelte Messwerte beim periodischen Polling:**
  Beim wiederholten Abfragen eines Messstations-Prozesses können Überlappungen auftreten. Durch Abfrage mit `?since=<letzterZeitstempel>` kombiniert mit idempotenter Speicherung über `MeasurementRepository.saveIfAbsent(...)` (Deduplizierung anhand der Measurement-UUID) werden Duplikate zuverlässig verhindert.
- **Spring Security 401/403 im XML-Modus:**
  Standardmäßig liefert Spring Security bei `401`/`403` leere Bodies oder HTML-Fehlerseiten. Durch einen eigenen `RestSecurityExceptionHandler` (der sowohl `AuthenticationEntryPoint` als auch `AccessDeniedHandler` implementiert) wertet die Anwendung den `Accept`-Header aus und serialisiert `ErrorResponse` einheitlich als JSON oder XML.
- **Zirkuläre Abhängigkeiten bei `PasswordEncoder` & `SecurityConfig`:**
  Um einen Bean-Zyklus zwischen `SecurityConfig` und `UserAccountStore` zu vermeiden, wurden `PasswordEncoder` und `RestClient` in eine eigene Konfigurationsklasse (`AppBeanConfig`) ausgelagert.
- **XSS-Prävention & Token-Speicherung im Webclient:**
  Der ursprüngliche Webclient fügte API-Werte per String-Konkatenation in `.html(...)` ein. Im Zuge des Sicherheitskonzepts wurden alle dynamischen Ausgaben auf `.text(...)` umgestellt und das JWT ausschließlich im JavaScript-Arbeitsspeicher statt in `localStorage` gehalten.
- **Ausfall einzelner Stations-Prozesse:**
  Bei einem nicht erreichbaren Stations-Prozess darf die Polling-Schleife der Zentrale nicht abbrechen. Durch kurze Connect-/Read-Timeouts (3 s / 5 s) und isoliertes Fehlerhandling pro Station wird lediglich die betroffene Station als `OFFLINE` markiert, während alle übrigen Stationen weiter synchronisiert werden.
