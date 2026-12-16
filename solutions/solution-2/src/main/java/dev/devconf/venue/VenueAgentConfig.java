package dev.devconf.venue;

import java.util.List;

import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.spec.AgentCapabilities;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.spec.AgentInterface;
import org.a2aproject.sdk.spec.AgentSkill;
import org.a2aproject.sdk.spec.TransportProtocol;

import org.springframework.ai.agent.Agent;
import org.springframework.ai.agent.a2a.server.AgentExecutorAdapter;
import org.springframework.ai.agent.a2a.server.ConvertingAgent;
import org.springframework.ai.agent.chatclient.ChatClientAgent;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class VenueAgentConfig {

    @Value("${a2a.agent.name}")
    private String agentName;

    @Value("${a2a.agent.description}")
    private String agentDescription;

    @Value("${a2a.agent.version}")
    private String agentVersion;

    @Value("${a2a.agent.url}")
    private String agentUrl;

    @Bean
    public ChatClient venueChatClient(ChatClient.Builder builder, VenueTool venueTool) {
        return builder
                .defaultSystem("""
                        You are the DevConf 2026 Venue & On-Site Operations Agent.
                        You manage real-time venue information including room capacity via IoT sensors,
                        indoor navigation, and catering queue tracking.
                        You can reserve fast-track entry passes for attendees.
                        Always provide specific room names and capacity percentages.
                        """)
                .defaultTools(venueTool)
                .build();
    }

    @Bean
    public AgentCard agentCard() {
        return AgentCard.builder()
                .name(agentName)
                .description(agentDescription)
                .version(agentVersion)
                .supportedInterfaces(List.of(
                    new AgentInterface(
                        TransportProtocol.HTTP_JSON.asString(), agentUrl)
                ))
                .capabilities(AgentCapabilities.builder()
                        .streaming(false)
                        .pushNotifications(false)
                        .build())
                .skills(List.of(
                        AgentSkill.builder()
                                .id("room-capacity")
                                .name("Room Capacity Check")
                                .description("Check real-time room capacity and occupancy from IoT sensors.")
                                .tags(List.of("venue", "iot", "capacity"))
                                .examples(List.of("Is Hall B full?", "How many seats are left in Room 201?"))
                                .build(),
                        AgentSkill.builder()
                                .id("indoor-map")
                                .name("Indoor Navigation")
                                .description("Get walking directions between rooms and areas in the venue.")
                                .tags(List.of("venue", "navigation", "directions"))
                                .examples(List.of("How do I get from the entrance to Hall B?"))
                                .build(),
                        AgentSkill.builder()
                                .id("catering-queue")
                                .name("Catering Queue Status")
                                .description("Check current queue lengths and wait times at catering stations.")
                                .tags(List.of("venue", "catering", "food"))
                                .examples(List.of("Where is the shortest food queue?"))
                                .build(),
                        AgentSkill.builder()
                                .id("entry-pass")
                                .name("Fast-Track Entry Pass")
                                .description("Reserve a fast-track entry pass for priority seating at a session room.")
                                .tags(List.of("venue", "pass", "reservation"))
                                .examples(List.of("Reserve a fast-track pass for Hall B"))
                                .build()
                ))
                .defaultInputModes(List.of("text"))
                .defaultOutputModes(List.of("text"))
                .build();
    }

    @Bean
    public AgentExecutor agentExecutor(ChatClient venueChatClient) {
        // A Spring AI agent: text in, text out, with the system prompt and tools of the ChatClient
        Agent<String, String> venueAgent = ChatClientAgent.builder(venueChatClient)
                .name(agentName)
                .description(agentDescription)
                .build();

        // Converts A2A message parts to the agent's input and its output to A2A artifacts,
        // and drives the A2A task lifecycle (working, completed, failed, canceled)
        return new AgentExecutorAdapter(ConvertingAgent.builder(venueAgent).build());
    }
}
