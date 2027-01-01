#!/usr/bin/env bash
set -euo pipefail

if [ $# -lt 1 ]; then
  echo "Usage: $0 <backup.sql|backup.sql.gz>"
  exit 1
fi

BACKUP_FILE="$1"
if [[ "$BACKUP_FILE" == *.gz ]]; then
  gunzip -c "$BACKUP_FILE" | mysql -h "${DB_HOST:-localhost}" -P "${DB_PORT:-3306}" -u "${DB_USERNAME:-recordyourwork_app}" -p"${DB_PASSWORD}" "${DB_NAME:-recordyourwork}"
else
  mysql -h "${DB_HOST:-localhost}" -P "${DB_PORT:-3306}" -u "${DB_USERNAME:-recordyourwork_app}" -p"${DB_PASSWORD}" "${DB_NAME:-recordyourwork}" < "$BACKUP_FILE"
fi
echo "Restore completed from $BACKUP_FILE"
