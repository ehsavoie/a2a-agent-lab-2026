# Exercise 2: The Venue & On-Site Operations Agent — Spring Boot + Spring AI

**Time:** 20 minutes

> _"Maya arrives at the convention center. Hall B's talk on 'Scaling Vector Indexing in Enterprise Meshes' is about to start — but after her delayed flight, she's not sure there's still room. She types: 'Is Hall B full? Can I get a fast-track entry pass?'"_

## Overview

In this exercise you will build the **Venue & On-Site Operations Agent** — a Spring Boot microservice using **[Spring AI](https://docs.spring.io/spring-ai/reference/) 2.1** for the LLM and **[Spring AI Agent](https://github.com/spring-projects-experimental/spring-ai-agent)** for A2A protocol support. It manages real-time venue data via simulated IoT sensors, indoor navigation, and catering queue tracking.

This is your second A2A agent, and it runs on a completely different Java framework. The key learning: **the AgentCard contract is the interface, not the framework**. An A2A client that talks to your Quarkus agent from Exercise 1 will talk to this Spring Boot agent without any code changes.

### What you will learn

| Concept | What it is |
|---------|-----------|
| **Spring AI + Spring AI Agent** | How to produce AgentCard and AgentExecutor as Spring `@Bean` components |
| **ChatClient → ChatClientAgent** | Turning a Spring AI `ChatClient` into an agent, then into an A2A `AgentExecutor` |
| **Spring AI @Tool** | Exposing simulated sensor readings through `@Tool` / `@ToolParam` annotations |
| **Cross-framework interop** | Two agents on different frameworks, same A2A protocol |

---

## Key Insight: Same Protocol, Different Framework

```
┌──────────────────────┐     ┌──────────────────────────┐
│ Schedule & Content   │     │ Venue & On-Site Ops      │
│ Advisor              │     │ Agent                    │
│ Quarkus (Java A2A SDK)       │     │ Spring Boot (Spring AI)  │
│ :8080                │     │ :8081                    │
└──────────┬───────────┘     └──────────┬───────────────┘
           │                            │
           └────────────┬───────────────┘
                        │
               ┌────────▼────────┐
               │  Same A2A       │
               │  Protocol       │
               │  Same SDK       │
               │  Different      │
               │  Skills         │
               └─────────────────┘
```

An A2A client only needs the agent's URL. It fetches the AgentCard, reads the skills, sends messages. The framework behind the URL is invisible.

---

## Spring Boot vs Quarkus (Java A2A SDK)

Before writing code, let's compare the two frameworks side by side:

| Aspect | Quarkus / Java A2A SDK (Exercise 1) | Spring Boot (Exercise 2) |
|--------|-------------------------------|--------------------------|
| Bean registration | `@ApplicationScoped` | `@Component` |
| Producer method | `@Produces` | `@Bean` in `@Configuration` |
| AI framework | LangChain4j (`@RegisterAiService`) | Spring AI (`ChatClient`) |
| A2A integration | A2A Java SDK (Quarkus reference server) | [Spring AI Agent](https://github.com/spring-projects-experimental/spring-ai-agent) (`AgentExecutorAdapter`) + A2A Java SDK REST transport |
| AgentExecutor | Hand-written, with `AgentEmitter` | `AgentExecutorAdapter` drives the task lifecycle |
| Tool annotation | `@Tool("desc")` | `@Tool(description = "desc")` |
| AgentCard path | `/.well-known/agent-card.json` | `/.well-known/agent-card.json` |
| Config injection | `@ConfigProperty` (MicroProfile) | `@Value` (Spring) |
| Startup | `mvn quarkus:dev` | `mvn spring-boot:run` |

The A2A protocol (AgentCard contract, SendMessage/GetTask methods) is identical. Both use the same `org.a2aproject.sdk` types (A2A Java SDK 1.4.0). Only the DI wiring, the AI framework and the way the `AgentExecutor` is built differ.

> **Incubating:** Spring AI Agent (0.8.0, built on Spring AI 2.1) is incubating in `spring-projects-experimental` and is planned to move into Spring AI 3.0, so its API may still change.

---

## Step 1: Explore the Project

Open the exercise project:

```bash
cd exercises/exercise-2-venue-agent
```

Check `pom.xml` — key dependencies (Spring Boot 4.2, Spring AI 2.1):
- `spring-boot-starter-web` — embedded HTTP server
- `spring-ai-starter-model-openai` — Spring AI with OpenAI (Responses API)
- `spring-ai-agent-a2a-server` — Spring AI Agent's bridge from a Spring AI agent to an A2A `AgentExecutor`
- `a2a-java-sdk-transport-rest` — the A2A Java SDK's REST (HTTP+JSON) transport

Spring AI Agent has no HTTP layer of its own, so the provided `dev.devconf.venue.a2a` package hosts the A2A Java SDK server in Spring Boot. You don't need to change it:
- `A2AServerConfig` — wires the SDK's task store, event bus and request handler around your `AgentCard` and `AgentExecutor` beans
- `A2ARestController` — serves the REST transport (`/.well-known/agent-card.json`, `/message:send`, `/tasks/...`) with Spring MVC
- `SpringRestTransportMetadata` — tells the SDK that the HTTP+JSON transport is available, so it accepts the AgentCard

---

## Step 2: Build the VenueTool

The `VenueTool` provides IoT-style venue data to the LLM. Instead of reading from a JSON file (like the Session Agent), this agent has hardcoded venue data that simulates real-time sensor readings.

Open `src/main/java/dev/devconf/venue/VenueTool.java`:

```java
@Component
public class VenueTool {

    private Map<String, RoomInfo> rooms;
    private Map<String, CateringStation> cateringStations;

    public record RoomInfo(String name, int capacity, int occupancyPercent) {
        public int available() {
            return capacity - (capacity * occupancyPercent / 100);
        }
    }
```

Four tools are exposed to the LLM using Spring AI's `@Tool` and `@ToolParam` annotations:

- **`checkRoomCapacity(String roomName)`** — Returns real-time occupancy from IoT sensors (capacity, current %, available seats, status)
- **`getIndoorDirections(String from, String to)`** — Walking directions between rooms and landmarks
- **`getCateringStatus()`** — Queue lengths and wait times at all catering stations
- **`reserveEntryPass(String attendeeName, String roomName)`** — Reserves a fast-track entry pass with a unique pass ID

> **Key insight:** In a production system, these tool methods would call actual IoT APIs and venue management systems. For the lab, the hardcoded data simulates what those APIs would return.

---

## Step 3: Wire with Spring Configuration

Open `src/main/java/dev/devconf/venue/VenueAgentConfig.java`:

```java
@Configuration
public class VenueAgentConfig {

    @Bean
    public ChatClient venueChatClient(ChatClient.Builder builder, VenueTool venueTool) {
        return builder
                .defaultSystem("""
                        You are the DevConf 2026 Venue & On-Site Operations Agent.
                        ...
                        """)
                .defaultTools(venueTool)
                .build();
    }

    @Bean
    public AgentCard agentCard() {
        return AgentCard.builder()
                .name(agentName)
                .version(agentVersion)
                .supportedInterfaces(List.of(
                    new AgentInterface(
                        TransportProtocol.HTTP_JSON.asString(), agentUrl)))
                .capabilities(AgentCapabilities.builder()
                        .streaming(false)
                        .pushNotifications(false)
                        .build())
                .skills(List.of(
                    AgentSkill.builder()
                        .id("room-capacity")
                        .name("Room Capacity Check")
                        .description("Check real-time room capacity from IoT sensors.")
                        .build(),
                    // ... indoor-map, catering-queue, entry-pass ...
                ))
                .build();
    }

    @Bean
    public AgentExecutor agentExecutor(ChatClient venueChatClient) {
        // A Spring AI agent: text in, text out
        Agent<String, String> venueAgent = ChatClientAgent.builder(venueChatClient)
                .name(agentName)
                .description(agentDescription)
                .build();

        // A2A parts in, A2A artifacts out, task lifecycle handled for you
        return new AgentExecutorAdapter(ConvertingAgent.builder(venueAgent).build());
    }
}
```

The `ChatModel` behind the `ChatClient.Builder` is auto-configured by Spring AI from `application.properties`. The `venueChatClient()` bean carries the system message and registers the `VenueTool` methods as tools.

The `AgentExecutor` is built in three layers:
1. **`ChatClientAgent`** — a Spring AI Agent `Agent<String, String>` backed by the `ChatClient`
2. **`ConvertingAgent`** — turns the A2A message text parts into the agent's `String` input, and its `String` output into an A2A text artifact
3. **`AgentExecutorAdapter`** — the A2A Java SDK `AgentExecutor`: it submits and starts the task, adds the artifacts, then completes, fails or cancels the task

Compare this with Exercise 1:
- `@Bean` replaces `@Produces`
- `@Value` replaces `@ConfigProperty`
- A Spring AI `ChatClient` replaces the `@RegisterAiService` interface
- `AgentExecutorAdapter` replaces the hand-written `AgentExecutor` and its `AgentEmitter` calls
- Same `AgentCard.builder()` and `AgentExecutor` SDK types

---

## Step 4: Configure and Run

Check `src/main/resources/application.properties`:

```properties
server.port=8081

spring.ai.openai.api-key=${OPENAI_API_KEY}
spring.ai.openai.chat.api=responses
spring.ai.openai.responses.model=gpt-6-luna
spring.ai.openai.responses.reasoning-effort=medium

spring.ai.chat.client.observations.log-prompt=true
spring.ai.chat.client.observations.log-completion=true

a2a.agent.name=Venue & On-Site Operations Agent
a2a.agent.description=Manages real-time venue operations including IoT room capacity, indoor mapping, and catering tracking
a2a.agent.version=1.0.0
a2a.agent.url=http://localhost:8081

a2a.authorization.required=false
```

`spring.ai.openai.chat.api=responses` selects the OpenAI Responses API. `a2a.authorization.required=false` turns off the A2A SDK's per-user task authorization for the lab, as in Exercise 1. The other A2A SDK settings keep the defaults from the SDK's `META-INF/a2a-defaults.properties`.

Create an OpenAI API key with API billing enabled and export it before starting. This configuration uses `gpt-6-luna` through the Responses API at medium reasoning effort. ChatGPT subscriptions do not cover API usage, and the GPT-6 Luna API Free tier is unsupported.

```bash
export OPENAI_API_KEY=your-api-key-here
mvn spring-boot:run
```

---

## Step 5: Test Your Agent

### 5a. Fetch the AgentCard

```bash
curl -s http://localhost:8081/.well-known/agent-card.json | jq .
```

You should see the agent's card with skills: `room-capacity`, `indoor-map`, `catering-queue`, `entry-pass`.

### 5b. Check Room Capacity

```bash
curl -s -X POST http://localhost:8081/message:send \
  -H 'Content-Type: application/json' \
  -H 'A2A-Version: 1.0' \
  -d '{
    "message": {
      "messageId": "msg-1",
      "role": "ROLE_USER",
      "parts": [{"text": "Is Hall B full? How many seats are left?"}]
    }
  }' | jq .
```

The agent should report Hall B at 60% capacity with ~200 available seats.

### 5c. Reserve a Fast-Track Pass

```bash
curl -s -X POST http://localhost:8081/message:send \
  -H 'Content-Type: application/json' \
  -H 'A2A-Version: 1.0' \
  -d '{
    "message": {
      "messageId": "msg-2",
      "role": "ROLE_USER",
      "parts": [{"text": "Reserve a fast-track entry pass for Maya at Hall B"}]
    }
  }' | jq .
```

You should get a confirmation with a unique pass ID.

### 5d. Retrieve a Task by ID

The REST `SendMessage` response includes a task ID at `task.id`. You can retrieve the full task state at any time using the REST `GetTask` endpoint:

```bash
TASK_ID="<id from task.id>" # Replace the placeholder with the SendMessage response value
curl -s "http://localhost:8081/tasks/${TASK_ID}" \
  -H 'A2A-Version: 1.0' | jq .
```

This returns the complete task with its status, messages, and artifacts — useful for polling long-running tasks or retrieving results later.

---

## Step 6: Cross-Runtime Verification

With both agents running (Exercise 1 on port 8080, Exercise 2 on port 8081), verify they both speak the same protocol:

### Compare AgentCards

```bash
# Exercise 1 (Quarkus)
curl -s http://localhost:8080/.well-known/agent-card.json \
  | jq '{name, skills: [.skills[].id]}'

# Exercise 2 (Spring Boot)
curl -s http://localhost:8081/.well-known/agent-card.json \
  | jq '{name, skills: [.skills[].id]}'
```

You should see **different skills** from each agent — but the **same A2A protocol structure**.

### Send Messages to Both

```bash
# Ask the Schedule Advisor about sessions (JSON-RPC)
curl -s -X POST http://localhost:8080/ \
  -H 'Content-Type: application/json' \
  -H 'A2A-Version: 1.0' \
  -d '{"jsonrpc":"2.0","method":"SendMessage","params":{"message":{"messageId":"msg-1","role":"ROLE_USER","parts":[{"text":"What agentic AI sessions are available on October 7?"}]}},"id":"1"}' \
  | jq .result.task.status.state

# Ask the Venue Agent about room capacity (REST)
curl -s -X POST http://localhost:8081/message:send \
  -H 'Content-Type: application/json' \
  -H 'A2A-Version: 1.0' \
  -d '{"message":{"messageId":"msg-1","role":"ROLE_USER","parts":[{"text":"Is Hall B full?"}]}}' \
  | jq .task.status.state
```

Both should return `"TASK_STATE_COMPLETED"` — different skills, different frameworks, same protocol.

---

## Checkpoint

At this point you should have:

- [x] A Spring Boot agent running on port 8081
- [x] Four venue-focused skills: room-capacity, indoor-map, catering-queue, entry-pass
- [x] IoT-style tool data with real-time capacity readings
- [x] Two agents on two different frameworks, both speaking A2A
- [x] The realization that **the AgentCard is the contract** — the framework is invisible to clients

**You now have two agents in the mesh.** The Schedule Advisor knows about sessions. The Venue Agent knows about rooms, directions, and catering. Neither agent knows the other exists — but in Exercise 5, the Orchestrator will discover both and route queries to the right one.

---

> **Maya's story continues:** The Venue Agent confirmed Hall B is at 60% capacity and reserved a fast-track entry pass (FTP-A3B7C9D1) for Maya. She can walk right in. But first — how does she get from the airport to the venue? That's the Travel Agent's job, in Exercise 3.

---

> **Troubleshooting:**
>
> - **Authentication or billing error**: Check `OPENAI_API_KEY` and confirm API billing is enabled. ChatGPT subscriptions do not cover API usage, and the GPT-6 Luna API Free tier is unsupported.
> - **Port conflict**: Make sure no other service is running on port 8081.
> - **Missing `ChatClient.Builder` bean**: Ensure `spring-ai-starter-model-openai` is on the classpath and `spring.ai.openai.api-key` is set: Spring AI auto-configures the OpenAI chat model behind the builder.
> - **`message:send` returns `TASK_STATE_FAILED`**: The agent call failed, most often because of the OpenAI key or billing. The server log shows the cause.
> - **`AgentCard specifies transport interfaces for unavailable transports`**: `META-INF/services/org.a2aproject.sdk.server.TransportMetadata` must list `dev.devconf.venue.a2a.SpringRestTransportMetadata`.
