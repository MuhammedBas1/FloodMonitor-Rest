#!/usr/bin/env bash
set -euo pipefail

# Startet das verteilte Hochwasser-Fruehwarnsystem:
# - 4 unabhaengige Messstations-Prozesse (Ports 8081-8084)
# - 1 Zentrale-Prozess (Port 8080), der regelmaessig alle Stationen abfragt

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

if [ -f ".env" ]; then
  set -a
  # shellcheck disable=SC1091
  source ".env"
  set +a
fi

# Generiere ein ephemeres Shared Secret fuer die interne Stations-Kommunikation, falls nicht gesetzt
if [ -z "${FLOODMONITOR_STATION_TOKEN:-}" ]; then
  export FLOODMONITOR_STATION_TOKEN
  FLOODMONITOR_STATION_TOKEN="$(head -c 32 /dev/urandom | od -An -tx1 | tr -d ' \n')"
fi

echo "==> Baue ausfuehrbares Spring-Boot-JAR..."
./gradlew bootJar -q

JAR_FILE="$(ls -1 build/libs/*.jar | grep -v plain | head -n 1)"
mkdir -p .pids logs

start_process() {
  local name="$1"
  local profiles="$2"
  echo "==> Starte Prozess '${name}' (Profile: ${profiles})..."
  nohup java -jar "$JAR_FILE" --spring.profiles.active="$profiles" > "logs/${name}.log" 2>&1 &
  echo $! > ".pids/${name}.pid"
}

start_process "station1" "station,station1"
start_process "station2" "station,station2"
start_process "station3" "station,station3"
start_process "station4" "station,station4"

echo "==> Warte kurz auf den Start der Messstations-Prozesse..."
sleep 4

start_process "central" "central"

CENTRAL_PORT="${SERVER_PORT:-${DEFAULT_APP_PORT:-8080}}"
echo ""
echo "Alle 5 Prozesse wurden gestartet:"
echo "  - Station 1 (ST-001, Wien/Donau):     http://localhost:8081  (PID $(cat .pids/station1.pid))"
echo "  - Station 2 (ST-002, Linz/Donau):     http://localhost:8082  (PID $(cat .pids/station2.pid))"
echo "  - Station 3 (ST-003, Salzburg/Salz.): http://localhost:8083  (PID $(cat .pids/station3.pid))"
echo "  - Station 4 (ST-004, Graz/Mur):       http://localhost:8084  (PID $(cat .pids/station4.pid))"
echo "  - Zentrale (Webclient & REST-API):    http://localhost:${CENTRAL_PORT}  (PID $(cat .pids/central.pid))"
echo "  - Swagger UI:                         http://localhost:${CENTRAL_PORT}/swagger-ui.html"
echo ""
echo "Stoppen mit: ./scripts/stop-distributed.sh"
