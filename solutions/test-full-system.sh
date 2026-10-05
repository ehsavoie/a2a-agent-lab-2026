#!/usr/bin/env bash
# Full system smoke test for the DevSphere Concierge (Exercise 5)
# Run this after the Concierge (:8080) and Orchestrator (:8090) are started.

set -euo pipefail

RED='\033[0;31m'
GREEN='\033[0;32m'
YELLOW='\033[1;33m'
NC='\033[0m'

pass() { echo -e "${GREEN}✓ $1${NC}"; }
fail() { echo -e "${RED}✗ $1${NC}"; exit 1; }
info() { echo -e "${YELLOW}→ $1${NC}"; }

echo "============================================"
echo "  DevSphere — Full System Test"
echo "============================================"
echo

# Test 1: AgentCard discovery for Concierge tenants
info "Testing AgentCard discovery (Concierge :8080 tenants)..."

for tenant in schedule venue travel expense; do
    name=$(curl -s "http://localhost:8080/.well-known/${tenant}/agent-card.json" 2>/dev/null \
        | python3 -c "import sys,json; print(json.load(sys.stdin).get('name',''))" 2>/dev/null || echo "")
    if [ -n "$name" ]; then
        pass "Concierge /${tenant}: ${name}"
    else
        echo -e "${YELLOW}⚠ Concierge /${tenant}: not reachable${NC}"
    fi
done

# Also check standalone Expense Agent if running
name=$(curl -s "http://localhost:8082/.well-known/agent-card.json" -H "A2A-Version: 1.0" 2>/dev/null \
    | python3 -c "import sys,json; print(json.load(sys.stdin).get('name',''))" 2>/dev/null || echo "")
if [ -n "$name" ]; then
    pass "Standalone Expense Agent (:8082): ${name}"
fi

echo

# Test 2: Schedule Agent (JSON-RPC via Concierge tenant)
info "Testing Schedule Agent (JSON-RPC :8080/schedule)..."
RESPONSE=$(curl -s -X POST http://localhost:8080/schedule \
    -H "Content-Type: application/json" \
    -H "A2A-Version: 1.0" \
    -d '{
        "jsonrpc": "2.0",
        "method": "SendMessage",
        "params": {
            "message": {
                "messageId": "msg-1",
                "role": "ROLE_USER",
                "parts": [{"text": "What sessions about agentic AI are available on October 7?"}]
            }
        },
        "id": "test-1"
    }' 2>/dev/null || echo "")

if echo "$RESPONSE" | python3 -c "import sys,json; d=json.load(sys.stdin); assert 'result' in d" 2>/dev/null; then
    pass "Schedule Agent responded successfully"
else
    fail "Schedule Agent failed to respond"
fi

echo

# Test 3: Venue Agent (REST via Concierge tenant)
info "Testing Venue Agent (REST :8080/venue)..."
RESPONSE=$(curl -s -X POST http://localhost:8080/venue/message:send \
    -H "Content-Type: application/json" \
    -H "A2A-Version: 1.0" \
    -d '{
        "message": {
            "messageId": "msg-1",
            "role": "ROLE_USER",
            "parts": [{"text": "Is Hall B full? Can I get a fast-track entry pass?"}]
        }
    }' 2>/dev/null || echo "")

if echo "$RESPONSE" | python3 -c "import sys,json; d=json.load(sys.stdin); assert 'task' in d or 'result' in d" 2>/dev/null; then
    pass "Venue Agent responded successfully"
else
    fail "Venue Agent failed to respond"
fi

echo

# Test 4: Travel Agent (REST via Concierge tenant)
info "Testing Travel Agent (REST :8080/travel)..."
RESPONSE=$(curl -s -X POST http://localhost:8080/travel/message:send \
    -H "Content-Type: application/json" \
    -H "A2A-Version: 1.0" \
    -d '{
        "message": {
            "messageId": "msg-1",
            "role": "ROLE_USER",
            "parts": [{"text": "My flight was delayed. How do I get to Kinepolis Antwerp quickly?"}]
        }
    }' 2>/dev/null || echo "")

if echo "$RESPONSE" | python3 -c "import sys,json; d=json.load(sys.stdin); assert 'task' in d or 'result' in d" 2>/dev/null; then
    pass "Travel Agent responded successfully"
else
    fail "Travel Agent failed to respond"
fi

echo

# Test 5: Expense Agent (JSON-RPC via Concierge tenant)
info "Testing Expense Agent (JSON-RPC :8080/expense)..."
RESPONSE=$(curl -s --max-time 60 -X POST http://localhost:8080/expense \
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
        "id": "test-4"
    }' 2>/dev/null || echo "")

if echo "$RESPONSE" | python3 -c "import sys,json; d=json.load(sys.stdin); assert 'result' in d" 2>/dev/null; then
    pass "Expense Agent responded successfully"
else
    fail "Expense Agent failed to respond"
fi

echo

# Test 6: Orchestrator REST API (Maya's full scenario)
info "Testing Orchestrator REST API (:8090/api/query) with Maya's scenario..."
info "This may take 60-120 seconds due to multiple LLM calls..."
RESPONSE=$(curl -s --max-time 180 -X POST http://localhost:8090/api/query \
    -H "Content-Type: application/json" \
    -d '{
        "query": "My flight was delayed so I missed the morning shuttle. I'\''m interested in agentic AI and Java agents — what talks should I catch today, how do I get to the venue quickly, and can you log my taxi receipt?"
    }' 2>/dev/null || echo "")

if echo "$RESPONSE" | python3 -c "import sys,json; d=json.load(sys.stdin); assert 'response' in d and d['response']" 2>/dev/null; then
    pass "Orchestrator responded successfully to Maya's scenario"
    echo "$RESPONSE" | python3 -c "import sys,json; print(json.load(sys.stdin)['response'][:300] + '...')" 2>/dev/null || true
else
    fail "Orchestrator failed to respond"
fi

echo
echo "============================================"
echo -e "${GREEN}  All tests passed!${NC}"
echo "============================================"
echo
info "Web UI: http://localhost:8090"
