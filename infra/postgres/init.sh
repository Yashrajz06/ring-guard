#!/usr/bin/env bash
# Runs once on first Postgres start (empty volume).
# Creates one database + one owner role per service (spec §6: each service owns its schema).
set -euo pipefail

create_db() {
  local db=$1 password=$2
  echo "Creating role and database: ${db}"
  psql -v ON_ERROR_STOP=1 --username "${POSTGRES_USER}" --dbname postgres <<-EOSQL
    CREATE ROLE ${db} WITH LOGIN PASSWORD '${password}';
    CREATE DATABASE ${db} OWNER ${db};
    REVOKE ALL ON DATABASE ${db} FROM PUBLIC;
EOSQL
}

create_db rw_ingestion "${RW_INGESTION_DB_PASSWORD:-rw_ingestion}"
create_db rw_graph     "${RW_GRAPH_DB_PASSWORD:-rw_graph}"
create_db rw_scoring   "${RW_SCORING_DB_PASSWORD:-rw_scoring}"
create_db rw_cases     "${RW_CASES_DB_PASSWORD:-rw_cases}"
create_db rw_sim       "${RW_SIM_DB_PASSWORD:-rw_sim}"

