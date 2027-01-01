#!/usr/bin/env bash
set -euo pipefail

BACKUP_DIR="${BACKUP_DIR:-./backups}"
mkdir -p "$BACKUP_DIR"
TIMESTAMP="$(date +%Y%m%d_%H%M%S)"
OUT_FILE="${BACKUP_DIR}/${DB_NAME:-recordyourwork}_${TIMESTAMP}.sql.gz"

mysqldump --single-transaction --routines --triggers \
  -h "${DB_HOST:-localhost}" \
  -P "${DB_PORT:-3306}" \
  -u "${DB_USERNAME:-recordyourwork_app}" \
  -p"${DB_PASSWORD}" \
  "${DB_NAME:-recordyourwork}" | gzip > "$OUT_FILE"

echo "Backup written to $OUT_FILE"
