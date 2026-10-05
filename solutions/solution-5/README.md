# Solution: Exercise 5 — Orchestrator & Concierge (Quarkus)

The complete working **Orchestrator & Concierge** — a multi-tenant Quarkus app that bundles all four specialist agents, plus a Quarkus REST gateway whose `@SupervisorAgent` LLM autonomously dispatches to them and synthesizes a unified response.

## What's Included

The full source lives in `../../exercises/exercise-5-orchestrator/`, split into two sub-projects:

### concierge/ (port 8080)

Hosts the four specialist agents as multi-tenancy tenants using the `a2a-java-extras-multitenancy` module.

| File | Purpose |
|------|---------|
| `schedule/*AgentCardProducer.java` | `@Produces @PublicAgentCard @Tenant("schedule")` — card served at `/.well-known/schedule/agent-card.json` |
| `schedule/*AgentExecutorProducer.java` | `@Produces @Tenant("schedule")` — routes tasks to the Schedule executor |
| `travel/*AgentCardProducer.java` | Same pattern for the Travel tenant |
| `venue/*AgentCardProducer.java` | Same pattern for the Venue tenant |
| `expense/*AgentCardProducer.java` | Same pattern for the Expense tenant |

The key wiring for each tenant requires three consistent `@Tenant` placements:
1. `@Tenant("name")` on the `@Produces @PublicAgentCard` AgentCard method
2. The tenant name as the third argument to `AgentInterface` (sets the JSON-RPC path suffix)
3. `@Tenant("name")` on the `@Produces` AgentExecutor method

### orchestrator/ (port 8090)

| File | Purpose |
|------|---------|
| `ScheduleAdvisorA2AAgent.java` | `@A2AClientAgent(a2aServerUrl="http://localhost:8080/", tenant="schedule", ...)` |
| `VenueA2AAgent.java` | `@A2AClientAgent(a2aServerUrl="http://localhost:8080/", tenant="venue", ...)` |
| `TravelA2AAgent.java` | `@A2AClientAgent(a2aServerUrl="http://localhost:8080/", tenant="travel", ...)` |
| `ExpenseA2AAgent.java` | `@A2AClientAgent(a2aServerUrl="http://localhost:8080/", tenant="expense", ...)` |
| `OrchestratorSupervisor.java` | `@SupervisorAgent` interface — LLM autonomously selects which sub-agents to call |
| `OrchestratorResource.java` | JAX-RS `POST /api/query` endpoint; web UI served at the root |

## Architecture

```
  Browser / curl
       |
       v  POST /api/query
  +------------------------------------+
  |  Orchestrator (Quarkus) :8090      |
  |  @SupervisorAgent                  |
  |   LLM decides which agents to call |
  |  @A2AClientAgent sub-agents        |
  |  (all point to Concierge :8080)    |
  +------------------------------------+
       |
       v  A2A JSON-RPC
  +------------------------------------+
  |  Concierge (Quarkus) :8080         |
  |  /.well-known/schedule/agent-card  |
  |  /.well-known/venue/agent-card     |
  |  /.well-known/travel/agent-card    |
  |  /.well-known/expense/agent-card   |
  +------------------------------------+
```

## Prerequisites

- `OPENAI_API_KEY` set to an OpenAI API key with API billing enabled for `gpt-6-luna` through the Responses API at medium reasoning effort. ChatGPT subscriptions do not cover API usage.
- JDK 21+, Maven 3.9+

## How to Run

**Terminal 1 — Start the Concierge (all four agents on port 8080):**

```bash
export OPENAI_API_KEY=your-api-key-here
cd exercises/exercise-5-orchestrator/concierge
mvn quarkus:dev
```

**Terminal 2 — Start the Orchestrator (REST gateway on port 8090):**

```bash
export OPENAI_API_KEY=your-api-key-here
cd exercises/exercise-5-orchestrator/orchestrator
mvn quarkus:dev
```

## How to Verify

```bash
# Verify the Concierge serves each agent's card
curl http://localhost:8080/.well-known/schedule/agent-card.json | jq .name
curl http://localhost:8080/.well-known/venue/agent-card.json    | jq .name
curl http://localhost:8080/.well-known/travel/agent-card.json   | jq .name
curl http://localhost:8080/.well-known/expense/agent-card.json  | jq .name

# Send Maya's full scenario to the Orchestrator
curl -s -X POST http://localhost:8090/api/query \
  -H "Content-Type: application/json" \
  -d '{
    "query": "My flight was delayed so I missed the morning shuttle. What is the fastest way to get from Brussels Airport to Kinepolis Antwerp right now, and how much will it cost? I am interested in agentic AI and Java agents — which talks are still on today and do the rooms still have space? Once you have the transport cost, please log it as an expense for me and check my compliance status."
  }' | jq .response

# Check compliance separately
curl -s -X POST http://localhost:8090/api/query \
  -H "Content-Type: application/json" \
  -d '{"query": "Can you show me the full expense compliance report for Maya?"}' | jq .response
```

Or open [http://localhost:8090](http://localhost:8090) in your browser for the interactive chat web UI.

## What the Orchestrator Does with Maya's Query

The `@SupervisorAgent` fans the request out across all agents in one shot:

| Agent | Action |
|---|---|
| **Travel Agent** | Compares Bolt rideshare (35 min, €45, recommended) vs. disrupted NMBS train (55 min). The taxi fare is discovered here, not supplied by Maya. |
| **Schedule Agent** | Searches for agentic AI and Java talks available on 2026-10-07. |
| **Venue Agent** | Checks real-time room capacity for each suggested session. |
| **Expense Agent** | Receives the €45 taxi cost from the Travel Agent's answer and logs it (COMPLIANT — under the €200 transport cap). |
