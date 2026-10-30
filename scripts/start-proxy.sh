#!/bin/sh
set -eu
if [ "${1:-}" = run ]; then
  umask 077
  mkdir -p /data/authcrunch/sqlite
  chmod 700 /data/authcrunch/sqlite
  # The identity module requires a file before opening/initializing its schema.
  # Never truncate an existing account database.
  if [ ! -e /data/authcrunch/sqlite/accounts.db ]; then
    (set -C; : > /data/authcrunch/sqlite/accounts.db)
  fi
fi
exec caddy "$@"
