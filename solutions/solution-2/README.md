# Solution: Exercise 2 — Venue & On-Site Operations Agent (Spring Boot + Spring AI)

The complete working **Venue & On-Site Operations Agent** built with Spring Boot 4.2, [Spring AI](https://docs.spring.io/spring-ai/reference/) 2.1 and [Spring AI Agent](https://github.com/spring-projects-experimental/spring-ai-agent) for A2A, managing real-time IoT room capacity, indoor navigation, and catering tracking.

## What's Included

| File | Purpose |
|------|---------|
| `VenueTool.java` | Spring AI `@Tool` methods for room capacity (IoT sensors), indoor directions, catering, entry passes |
| `VenueAgentConfig.java` | Spring `@Configuration` with the `ChatClient` (system prompt + tools), the `AgentCard`, and the `AgentExecutor` (`ChatClientAgent` → `ConvertingAgent` → `AgentExecutorAdapter`) |
| `VenueAgentApplication.java` | Spring Boot main class |
| `a2a/A2AServerConfig.java` | Wires the A2A Java SDK server (task store, event bus, request handler, REST handler) in Spring |
| `a2a/A2ARestController.java` | Serves the A2A REST transport (`/.well-known/agent-card.json`, `/message:send`, `/tasks/...`) with Spring MVC |
| `a2a/SpringRestTransportMetadata.java` | Registers the HTTP+JSON transport with the SDK (`META-INF/services`) |
| `application.properties` | Port 8081, Spring AI OpenAI model and reasoning config, agent metadata, A2A SDK settings |

> Spring AI Agent (0.8.0) is incubating in `spring-projects-experimental`. It is planned to move into Spring AI 3.0, so its API may still change.

## Prerequisites

- `OPENAI_API_KEY` environment variable set with an OpenAI API key with API billing enabled for `gpt-6-luna` through the Responses API at medium reasoning effort. ChatGPT subscriptions do not cover API usage, and the GPT-6 Luna API Free tier is unsupported.
- JDK 21+, Maven 3.9+

## How to Run

```bash
export OPENAI_API_KEY=your-api-key-here
# From the repository root, run the matching solution:
cd solutions/solution-2
mvn spring-boot:run
```

`run-all.sh` launches the exercise project under `exercises/`. From the repository root, use it to run that version instead:

```bash
export OPENAI_API_KEY=your-api-key-here
./solutions/solution-2/run-all.sh
```

## How to Verify

```bash
# Check the AgentCard
curl -s http://localhost:8081/.well-known/agent-card.json | jq .

# Check room capacity (REST transport)
curl -s -X POST http://localhost:8081/message:send \
  -H 'Content-Type: application/json' \
  -H 'A2A-Version: 1.0' \
  -d '{
    "message": {
      "messageId": "msg-1",
      "role": "ROLE_USER",
      "parts": [{"text": "Is Hall B full? Can I get a fast-track entry pass?"}]
    }
  }' | jq .
```
