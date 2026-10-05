# Solution: Exercise 4 — Expense & Compliance Agent (WildFly 41)

The complete working **Expense & Compliance Agent** deployed on WildFly 41 using the Jakarta A2A SDK, plus a JAX-RS A2A client with a browser UI.

## What's Included

The full source lives in `../../exercises/exercise-4-expense-agent/`, split into two sub-projects:

### expense-agent (port 8082)

| File | Purpose |
|------|---------|
| `ExpenseTool.java` | `@Tool` methods for logging expenses, processing receipts, and checking compliance |
| `ExpenseService.java` | AI Service interface for expense operations |
| `ExpenseServiceProducer.java` | CDI producer that builds the AI Service with an OpenAI Responses API chat model (`gpt-6-luna`, medium reasoning effort) |
| `ExpenseAgentCardProducer.java` | Port-offset-aware AgentCard with multi-transport auto-detection (JSON-RPC always on; REST and gRPC enabled via Maven profiles `-Prest` / `-Pgrpc`) |
| `ExpenseAgentExecutorProducer.java` | CDI producer for the AgentExecutor |

### expense-client (port 8083)

| File | Purpose |
|------|---------|
| `ExpenseClientResource.java` | JAX-RS resource with three endpoints (`POST /api/expense`, `GET /api/expense/summary`, `GET /api/expense/compliance`) that call the expense agent via the Jakarta A2A SDK client |
| `index.html` | Browser UI — expense submission form and one-click report buttons |

### Key features

- **Compliance validation** — per-diem limits per category (meals ≤ €75, transport ≤ €200)
- **In-memory expense log** — no external database required
- **Multi-transport** — JSON-RPC always enabled; REST and gRPC via Maven profiles
- **Cross-agent data handoff** — `receipt-processing` skill consumes structured output from the Travel Agent's `receipt-extraction` skill

## Prerequisites

- `OPENAI_API_KEY` set to an OpenAI API key with API billing enabled for `gpt-6-luna` through the Responses API at medium reasoning effort. ChatGPT subscriptions do not cover API usage.
- No Docker or Podman needed for Exercise 4 (those are required only for Exercise 6).

```bash
export OPENAI_API_KEY=your-api-key-here
```

## How to Run

### Start the Expense Agent (port 8082)

```bash
cd exercises/exercise-4-expense-agent/expense-agent
mvn package
./target/wildfly/bin/standalone.sh -Djboss.socket.binding.port-offset=2
```

The Expense Agent starts on **port 8082** (WildFly with port offset 2).

### Start the Expense Client (port 8083)

```bash
cd exercises/exercise-4-expense-agent/expense-client
mvn package
./target/wildfly/bin/standalone.sh -Djboss.socket.binding.port-offset=3
```

The Expense Client starts on **port 8083** (WildFly with port offset 3).

## How to Verify

### Fetch the AgentCard

```bash
curl -s http://localhost:8082/.well-known/agent-card.json | jq .name
# → "Expense & Compliance Agent"
```

### Log an expense directly via JSON-RPC

```bash
curl -s -X POST http://localhost:8082/ \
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
    "id": "1"
  }' | jq .result.task.artifacts[0].parts[0].text
```

### Log an expense directly via REST

```bash
curl -s -X POST http://localhost:8082/message:send \
  -H "Content-Type: application/json" \
  -H "A2A-Version: 1.0" \
  -d '{
    "message": {
      "messageId": "msg-2",
      "role": "ROLE_USER",
      "parts": [{"text": "Log a taxi expense: vendor Bolt Belgium, amount 45 EUR, date 2026-10-07, ground transportation"}],
      "metadata": {}
    }
  }' | jq '.task.artifacts[0].parts[0].text'
```

### Use the Expense Client (curl)

```bash
# Log an expense through the client
curl -s -X POST http://localhost:8083/api/expense \
  -H "Content-Type: application/json" \
  -d '{
    "vendor": "Bolt Belgium",
    "amount": "45",
    "currency": "EUR",
    "date": "2026-10-07",
    "category": "Transportation",
    "description": "Taxi from Brussels Airport to Kinepolis Antwerp"
  }' | jq .response

# Get the expense summary
curl -s http://localhost:8083/api/expense/summary | jq .response

# Get the compliance status
curl -s http://localhost:8083/api/expense/compliance | jq .response
```

### Browser UI

Open [http://localhost:8083](http://localhost:8083) to use the Expense Portal — fill in vendor, amount, currency, date, category, and description, then submit. Two report buttons fetch the expense summary and compliance status.

## Cross-Agent Data Handoff

The Travel Agent's `receipt-extraction` skill outputs structured data that the Expense Agent's `receipt-processing` skill consumes directly:

```
Travel Agent                            Expense Agent
extract_receipt(query)         →        processReceipt(receiptData)
  {"vendor": "Bolt Belgium",             Validate: €45 < €200 limit ✓
   "amount": "45.00",                    Category: ground_transportation ✓
   "currency": "EUR",                    Log: EXP-001 created
   "date": "2026-10-07",                 Return: audit-ready entry
   "category": "ground_transportation"}
```
