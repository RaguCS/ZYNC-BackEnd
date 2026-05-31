#!/usr/bin/env bash
# Phase 7.6 — Run all k6 load test scenarios sequentially.
#
# Prerequisites:
#   - 9 ZYNC services running (./start-dev.sh)
#   - 7 infra containers up
#   - infra/supabase/e2e-fixtures.sql seeded (movie + category)
#   - infra/astra/chat-schema.cql applied (chat_messages table in Astra)
#
# Usage:    bash infra/k6/run-all.sh
# Outputs:  results/{scenario}.json — k6 summary JSON for each run

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "$0")" && pwd)"
RESULTS_DIR="$SCRIPT_DIR/results"
mkdir -p "$RESULTS_DIR"

run_scenario() {
  local name=$1
  local script=$2
  echo
  echo "═══════════════════════════════════════════════════════════════"
  echo "  Scenario: $name"
  echo "═══════════════════════════════════════════════════════════════"
  k6 run --summary-export "$RESULTS_DIR/${name}.json" "$SCRIPT_DIR/${script}" || true
}

run_scenario stream-token     stream-token.js
run_scenario chat-throughput  chat-throughput.js
run_scenario party-join       party-join.js

echo
echo "Done. Summaries written to: $RESULTS_DIR/"
ls -1 "$RESULTS_DIR/"
