#!/bin/sh
set -eu
cd "$(dirname "$0")/.."
if [ -e .env ]; then
  echo '.env already exists; leaving it unchanged.'
  exit 0
fi
umask 077
mkdir -p data config
chmod 700 data config
key=$(openssl rand -hex 32)
sed "s/GENERATE_ME/$key/" .env.example > .env
echo 'Created .env. Start the stack, then create an account from the homepage.'
