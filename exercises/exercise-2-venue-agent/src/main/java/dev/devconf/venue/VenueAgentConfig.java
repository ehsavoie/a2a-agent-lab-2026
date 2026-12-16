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
        // TODO: Use AgentCard.builder() to build and return the AgentCard.
        // Set name, description, version from the @Value injected fields.
        // Set supportedInterfaces with a single AgentInterface using TransportProtocol.HTTP_JSON.asString() and agentUrl.
        // Set capabilities (streaming: false, pushNotifications: false).
        // Set skills (see workshop instructions).
        // Set defaultInputModes and defaultOutputModes to List.of("text").
        return null;
    }

    @Bean
    public AgentExecutor agentExecutor(ChatClient venueChatClient) {
        // TODO: Expose the Spring AI agent over A2A.
        //
        //   1. Build an Agent<String, String> from the ChatClient:
        //      ChatClientAgent.builder(venueChatClient).name(agentName).description(agentDescription).build()
        //   2. Wrap it so it reads A2A message parts and returns A2A artifacts:
        //      ConvertingAgent.builder(venueAgent).build()
        //   3. Return new AgentExecutorAdapter(...) around the converting agent: it drives the
        //      A2A task lifecycle (working, completed, failed, canceled) for you.
        return null;
    }
}
