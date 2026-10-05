#!/usr/bin/env bash
# Start the Exercise 5 Concierge (port 8080) and Orchestrator (port 8090)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
PIDS=()

cleanup() {
  echo ""
  echo "Stopping Concierge and Orchestrator..."
  for pid in "${PIDS[@]}"; do
    kill "$pid" 2>/dev/null || true
  done
  wait 2>/dev/null
  echo "Done."
}
trap cleanup EXIT INT TERM

if [[ -z "${OPENAI_API_KEY:-}" ]]; then
  echo "[!!] OPENAI_API_KEY is not set — export a valid OpenAI API key with API billing enabled"
  exit 1
fi

echo "============================================"
echo "  DevSphere Orchestrator & Concierge"
echo "============================================"
echo ""
echo "Starting Concierge on port 8080 (all four agents)..."
cd "$ROOT/concierge"
mvn -q quarkus:dev -Dquarkus.console.enabled=false > /tmp/concierge.log 2>&1 &
PIDS+=($!)

echo "Waiting for Concierge to start (30 seconds)..."
sleep 30

# Verify Concierge tenant cards
ALL_OK=true
for tenant in schedule venue travel expense; do
  name=$(curl -s "http://localhost:8080/.well-known/${tenant}/agent-card.json" 2>/dev/null \
    | python3 -c "import sys,json; print(json.load(sys.stdin).get('name',''))" 2>/dev/null || echo "")
  if [ -n "$name" ]; then
    echo "  [OK] ${tenant}: ${name}"
  else
    echo "  [!!] ${tenant}: NOT READY — check /tmp/concierge.log"
    ALL_OK=false
  fi
done

if [ "$ALL_OK" = false ]; then
  echo ""
  echo "Concierge tenants are not ready. Check /tmp/concierge.log"
  exit 1
fi

echo ""
echo "Starting Orchestrator on port 8090..."
echo "Web UI will be at: http://localhost:8090"
echo ""
cd "$ROOT/orchestrator"
mvn quarkus:dev
