#!/usr/bin/env bash
set -euo pipefail

LOG_DIR="/tmp/ringwatch-logs"
SERVICES=(
  "gateway"
  "simulator"
  "case-service"
  "risk-scoring-service"
  "graph-builder"
  "ingestion-service"
)

for svc in "${SERVICES[@]}"; do
  pid_file="$LOG_DIR/$svc.pid"
  if [[ -f "$pid_file" ]]; then
    pid="$(cat "$pid_file")"
    if kill -0 "$pid" 2>/dev/null; then
      kill "$pid" 2>/dev/null || true
      echo "Stopped $svc (PID $pid)"
    fi
    rm -f "$pid_file"
  fi
done

