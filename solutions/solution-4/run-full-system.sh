#!/usr/bin/env bash
# Start the Expense & Compliance Agent and Expense Client (Exercise 4)
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
PIDS=()

cleanup() {
  echo ""
  echo "Stopping agents..."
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

EXPENSE_AGENT="$ROOT/expense-agent"
EXPENSE_CLIENT="$ROOT/expense-client"

echo "============================================"
echo "  DevSphere — Expense Agent (Exercise 4)"
echo "============================================"
echo ""

# Build and start expense-agent (port 8082)
echo "[1/2] Building Expense Agent..."
cd "$EXPENSE_AGENT"
mvn -q package
echo "[1/2] Starting Expense Agent (WildFly :8082)..."
"$EXPENSE_AGENT/target/wildfly/bin/standalone.sh" \
  -Djboss.socket.binding.port-offset=2 > /tmp/expense-agent.log 2>&1 &
PIDS+=($!)

# Build and start expense-client (port 8083)
echo "[2/2] Building Expense Client..."
cd "$EXPENSE_CLIENT"
mvn -q package
echo "[2/2] Starting Expense Client (WildFly :8083)..."
"$EXPENSE_CLIENT/target/wildfly/bin/standalone.sh" \
  -Djboss.socket.binding.port-offset=3 > /tmp/expense-client.log 2>&1 &
PIDS+=($!)

echo ""
echo "Waiting for agents to start (30 seconds)..."
sleep 30

echo ""
echo "============================================"
echo "  Verifying"
echo "============================================"

ALL_OK=true
for entry in "8082:Expense Agent" "8083:Expense Client"; do
  port="${entry%%:*}"
  label="${entry#*:}"
  name=$(curl -s "http://localhost:${port}/.well-known/agent-card.json" -H "A2A-Version: 1.0" 2>/dev/null \
    | python3 -c "import sys,json; print(json.load(sys.stdin).get('name',''))" 2>/dev/null || echo "")
  if [ -n "$name" ]; then
    echo "  [OK] ${label} (port ${port}): ${name}"
  else
    # Client has no AgentCard — check the root URL instead
    status=$(curl -s -o /dev/null -w "%{http_code}" "http://localhost:${port}/" 2>/dev/null || echo "000")
    if [ "$status" = "200" ]; then
      echo "  [OK] ${label} (port ${port}): running"
    else
      echo "  [!!] ${label} (port ${port}): NOT READY (check /tmp/${label// /-}.log)"
      ALL_OK=false
    fi
  fi
done

if [ "$ALL_OK" = false ]; then
  echo ""
  echo "Some agents are not ready. Check logs in /tmp/expense-agent.log and /tmp/expense-client.log"
  wait
  exit 1
fi

echo ""
echo "============================================"
echo "  Smoke Test"
echo "============================================"
echo ""
echo "Logging a taxi expense via JSON-RPC..."
curl -s --max-time 60 -X POST http://localhost:8082/ \
  -H "Content-Type: application/json" \
  -H "A2A-Version: 1.0" \
  -d '{
    "jsonrpc": "2.0",
    "method": "SendMessage",
    "params": {
      "message": {
        "messageId": "msg-1",
        "role": "ROLE_USER",
        "parts": [{"text": "Log a taxi expense: vendor Bolt Belgium, amount 45 EUR, date 2026-10-07, ground transportation"}]
      }
    },
    "id": "smoke-1"
  }' | python3 -m json.tool 2>/dev/null || echo "(no response)"

echo ""
echo "Browser UI: http://localhost:8083"
echo ""
echo "All agents running. Press Ctrl+C to stop."
wait
