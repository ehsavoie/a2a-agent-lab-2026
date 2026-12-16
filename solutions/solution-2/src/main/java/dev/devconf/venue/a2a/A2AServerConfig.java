package dev.devconf.venue.a2a;

import java.lang.reflect.Field;
import java.util.Optional;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.SynchronousQueue;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import org.a2aproject.sdk.server.AgentCardCacheMetadata;
import org.a2aproject.sdk.server.agentexecution.AgentExecutor;
import org.a2aproject.sdk.server.config.A2AConfigProvider;
import org.a2aproject.sdk.server.events.InMemoryQueueManager;
import org.a2aproject.sdk.server.events.MainEventBus;
import org.a2aproject.sdk.server.events.MainEventBusProcessor;
import org.a2aproject.sdk.server.requesthandlers.DefaultRequestHandler;
import org.a2aproject.sdk.server.tasks.InMemoryPushNotificationConfigStore;
import org.a2aproject.sdk.server.tasks.InMemoryTaskStore;
import org.a2aproject.sdk.spec.AgentCard;
import org.a2aproject.sdk.transport.rest.handler.RestHandler;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.env.Environment;
import org.springframework.util.ReflectionUtils;

/**
 * Hosts the A2A Java SDK server inside Spring Boot.
 * <p>
 * Spring AI Agent turns an agent into an A2A {@link AgentExecutor}, but does not serve it over
 * HTTP. This class does what the SDK's Quarkus/CDI integration would otherwise do: it wires the
 * in-memory task store, event bus and request handler around the {@code AgentExecutor} and
 * {@code AgentCard} beans, and exposes them through a {@link RestHandler} used by
 * {@link A2ARestController}. Nothing here is specific to the Venue Agent.
 */
@Configuration
@PropertySource("classpath:META-INF/a2a-defaults.properties")
public class A2AServerConfig {

    @Bean
    public A2AConfigProvider a2aConfigProvider(Environment environment) {
        return new A2AConfigProvider() {
            @Override
            public String getValue(String name) {
                return environment.getRequiredProperty(name);
            }

            @Override
            public Optional<String> getOptionalValue(String name) {
                return Optional.ofNullable(environment.getProperty(name));
            }
        };
    }

    @Bean
    public InMemoryTaskStore taskStore() {
        return new InMemoryTaskStore();
    }

    @Bean
    public MainEventBus mainEventBus() {
        return new MainEventBus();
    }

    @Bean
    public InMemoryQueueManager queueManager(InMemoryTaskStore taskStore, MainEventBus mainEventBus) {
        return new InMemoryQueueManager(taskStore, mainEventBus);
    }

    /** Started and stopped by Spring through its {@code @PostConstruct} / {@code @PreDestroy} methods. */
    @Bean
    public MainEventBusProcessor mainEventBusProcessor(MainEventBus mainEventBus, InMemoryTaskStore taskStore,
            InMemoryQueueManager queueManager) {
        // Push notifications are disabled in the AgentCard, so there is nothing to send.
        return new MainEventBusProcessor(mainEventBus, taskStore, (event, task) -> { }, queueManager);
    }

    /** Runs the agent; sized from the {@code a2a.executor.*} properties. */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService a2aAgentExecutorPool(A2AConfigProvider config) {
        ThreadPoolExecutor pool = new ThreadPoolExecutor(
                Integer.parseInt(config.getValue("a2a.executor.core-pool-size")),
                Integer.parseInt(config.getValue("a2a.executor.max-pool-size")),
                Long.parseLong(config.getValue("a2a.executor.keep-alive-seconds")), TimeUnit.SECONDS,
                new ArrayBlockingQueue<>(Integer.parseInt(config.getValue("a2a.executor.queue-capacity"))),
                daemonThreads("a2a-agent-executor-"));
        pool.allowCoreThreadTimeOut(true);
        return pool;
    }

    /** Consumes task events; the threads mostly block waiting on queues. */
    @Bean(destroyMethod = "shutdown")
    public ExecutorService a2aEventConsumerPool() {
        return new ThreadPoolExecutor(0, Integer.MAX_VALUE, 10, TimeUnit.SECONDS,
                new SynchronousQueue<>(), daemonThreads("a2a-event-consumer-"));
    }

    /**
     * The request handler and card metadata are created here rather than exposed as beans: they
     * carry CDI {@code @PostConstruct} methods that Spring would call without their injected fields.
     */
    @Bean
    public RestHandler restHandler(AgentCard agentCard, AgentExecutor agentExecutor, A2AConfigProvider config,
            InMemoryTaskStore taskStore, InMemoryQueueManager queueManager,
            MainEventBusProcessor mainEventBusProcessor,
            ExecutorService a2aAgentExecutorPool, ExecutorService a2aEventConsumerPool) {
        DefaultRequestHandler requestHandler = DefaultRequestHandler.builder()
                .agentExecutor(agentExecutor)
                .taskStore(taskStore)
                .queueManager(queueManager)
                .pushConfigStore(new InMemoryPushNotificationConfigStore())
                .mainEventBusProcessor(mainEventBusProcessor)
                .executor(a2aAgentExecutorPool)
                .eventConsumerExecutor(a2aEventConsumerPool)
                .authorizationRequired(Boolean.parseBoolean(config.getValue("a2a.authorization.required")))
                .populateReferredTasks(
                        Boolean.parseBoolean(config.getValue("a2a.request-context.populate-referred-tasks")))
                .pushNotificationsEnabled(false)
                .build();
        applyBlockingTimeouts(requestHandler, config);
        return new RestHandler(agentCard, new AgentCardCacheMetadata(agentCard, config),
                requestHandler, a2aAgentExecutorPool);
    }

    /**
     * The builder hard-codes the blocking-call timeouts (5 s for the agent), and has no setter for
     * them. A blocking {@code message:send} that takes longer returns a task that is still working,
     * which is too short for an LLM agent: apply the {@code a2a.blocking.*} values (30 s for the
     * agent by default) that the CDI integration would read.
     */
    private static void applyBlockingTimeouts(DefaultRequestHandler requestHandler, A2AConfigProvider config) {
        setIntField(requestHandler, "agentCompletionTimeoutSeconds",
                config.getValue("a2a.blocking.agent.timeout.seconds"));
        setIntField(requestHandler, "consumptionCompletionTimeoutSeconds",
                config.getValue("a2a.blocking.consumption.timeout.seconds"));
        setIntField(requestHandler, "reconciliationTimeoutSeconds",
                config.getValue("a2a.blocking.reconciliation.timeout.seconds"));
    }

    private static void setIntField(Object target, String name, String value) {
        Field field = ReflectionUtils.findField(target.getClass(), name, int.class);
        if (field == null) {
            throw new IllegalStateException(target.getClass().getName() + " has no field " + name);
        }
        ReflectionUtils.makeAccessible(field);
        ReflectionUtils.setField(field, target, Integer.parseInt(value));
    }

    private static ThreadFactory daemonThreads(String prefix) {
        AtomicInteger counter = new AtomicInteger(1);
        return runnable -> {
            Thread thread = new Thread(runnable, prefix + counter.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        };
    }
}
