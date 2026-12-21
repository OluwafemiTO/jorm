#!/usr/bin/env bash
# Usage: ./jorm.sh migrate --name add_bio   |   ./jorm.sh apply
set -euo pipefail
cd "$(dirname "$0")"
mvn -q -pl jorm-cli exec:java -Dexec.args="$*"