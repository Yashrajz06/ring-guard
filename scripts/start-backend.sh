#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")/.." && pwd)"
LOG_DIR="/tmp/ringwatch-logs"
mkdir -p "$LOG_DIR"

echo "==> [1/2] Packaging all RingWatch modules (skipping tests for fast startup)..."
cd "$ROOT_DIR"
mvn -o package -DskipTests -q || mvn package -DskipTests -q

SERVICES=(
  "ingestion-service:8081"
  "graph-builder:8082"
  "risk-scoring-service:8083"
  "case-service:8084"
  "simulator:8085"
  "gateway:8080"
)

echo "==> [2/2] Starting 6 Spring Boot microservices (logs in $LOG_DIR)..."
for entry in "${SERVICES[@]}"; do
  svc="${entry%%:*}"
  port="${entry##*:}"
  jar="$ROOT_DIR/services/$svc/target/$svc-0.1.0-SNAPSHOT.jar"
  pid_file="$LOG_DIR/$svc.pid"
  log_file="$LOG_DIR/$svc.log"

  if [[ -f "$pid_file" ]] && kill -0 "$(cat "$pid_file")" 2>/dev/null; then
    echo "  - $svc (:$port) is already running (PID $(cat "$pid_file"))"
  else
    nohup java -jar "$jar" > "$log_file" 2>&1 &
    echo $! > "$pid_file"
    echo "  - Started $svc (:$port) -> PID $(cat "$pid_file"), log: $log_file"
  fi
done

echo ""
echo "Waiting ~8s for services to bind ports 8080..8085..."
sleep 8
for entry in "${SERVICES[@]}"; do
  svc="${entry%%:*}"
  port="${entry##*:}"
  status="$(curl -s -o /dev/null -w "%{http_code}" "http://localhost:$port/actuator/health" || true)"
  echo "  [$svc :$port] /actuator/health -> HTTP $status"
done

echo ""
echo "Done! Tail logs anytime with: tail -f $LOG_DIR/*.log"
echo "Stop all services with:       ./scripts/stop-backend.sh"

