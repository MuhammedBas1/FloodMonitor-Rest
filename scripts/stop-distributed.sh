#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
cd "$ROOT_DIR"

if [ ! -d ".pids" ]; then
  echo "Keine laufenden Prozesse gefunden (.pids existiert nicht)."
  exit 0
fi

for pidfile in .pids/*.pid; do
  [ -e "$pidfile" ] || continue
  name="$(basename "$pidfile" .pid)"
  pid="$(cat "$pidfile")"
  if kill -0 "$pid" 2>/dev/null; then
    echo "Stoppe ${name} (PID ${pid})..."
    kill "$pid" || true
  fi
  rm -f "$pidfile"
done

echo "Alle Prozesse beendet."
