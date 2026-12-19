#!/usr/bin/env bash
# Creates RingWatch Kafka topics (idempotent: --if-not-exists).
# Partitioning follows spec §7:
#   rw.events.accepted  -> 1 partition (single-writer ordering stream for the Graph Builder MVP)
#   others              -> 3 partitions, keyed by cluster ID
set -euo pipefail

BOOTSTRAP="kafka:29092"
KT="/opt/kafka/bin/kafka-topics.sh --bootstrap-server ${BOOTSTRAP}"

create() {
  local topic=$1 partitions=$2 retention_ms=$3
  echo "Creating ${topic} (partitions=${partitions}, retention.ms=${retention_ms})"
  ${KT} --create --if-not-exists \
    --topic "${topic}" \
    --partitions "${partitions}" \
    --replication-factor 1 \
    --config retention.ms="${retention_ms}"
}

SEVEN_DAYS=604800000
THIRTY_DAYS=2592000000

# Long retention on the ordering stream: Graph Builder replays it for recovery (spec §8.8)
create rw.events.accepted   1 "${THIRTY_DAYS}"
create rw.clusters.changed  3 "${SEVEN_DAYS}"
create rw.alerts.raised     3 "${SEVEN_DAYS}"
create rw.cases.decisions   3 "${THIRTY_DAYS}"

# Dead-letter topics (one per consuming stream)
create rw.dlq.events.accepted  1 "${THIRTY_DAYS}"
create rw.dlq.clusters.changed 1 "${THIRTY_DAYS}"
create rw.dlq.alerts.raised    1 "${THIRTY_DAYS}"
create rw.dlq.cases.decisions  1 "${THIRTY_DAYS}"

echo "Topics:"
${KT} --list

