#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ -e .env ]; then
  echo '.env already exists; leaving it unchanged.'
  exit 0
fi
umask 077
mkdir -p caddy/data caddy/config voidauth/data/mailpit voidauth/config
chmod 700 caddy/data caddy/config voidauth/data voidauth/config
key=$(openssl rand -hex 32)
sed "s/GENERATE_ME/$key/" voidauth/.env.example > .env
echo 'Created .env and private data directories. Start the stack, then finish VoidAuth setup.'
