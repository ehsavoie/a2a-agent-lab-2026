package dev.devconf.venue.a2a;

import static org.a2aproject.sdk.server.ServerCallContext.TRANSPORT_KEY;
import static org.a2aproject.sdk.spec.A2AMethods.CANCEL_TASK_METHOD;
import static org.a2aproject.sdk.spec.A2AMethods.GET_TASK_METHOD;
import static org.a2aproject.sdk.spec.A2AMethods.LIST_TASK_METHOD;
import static org.a2aproject.sdk.spec.A2AMethods.SEND_MESSAGE_METHOD;
import static org.a2aproject.sdk.transport.rest.context.RestContextKeys.HEADERS_KEY;
import static org.a2aproject.sdk.transport.rest.context.RestContextKeys.METHOD_NAME_KEY;
import static org.a2aproject.sdk.transport.rest.context.RestContextKeys.TENANT_KEY;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;

import jakarta.servlet.http.HttpServletRequest;

import org.a2aproject.sdk.common.A2AHeaders;
import org.a2aproject.sdk.server.ServerCallContext;
import org.a2aproject.sdk.server.auth.UnauthenticatedUser;
import org.a2aproject.sdk.server.extensions.A2AExtensions;
import org.a2aproject.sdk.spec.A2AError;
import org.a2aproject.sdk.spec.InternalError;
import org.a2aproject.sdk.spec.TransportProtocol;
import org.a2aproject.sdk.transport.rest.handler.RestHandler;
import org.a2aproject.sdk.transport.rest.handler.RestHandler.HTTPRestResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Serves the A2A HTTP+JSON (REST) transport by delegating each route to the SDK's
 * {@link RestHandler}, which does the protocol work (parsing, validation, error mapping).
 * <p>
 * Only the operations this agent advertises are mapped: no streaming, no push notifications
 * and a single (default) tenant.
 */
@RestController
public class A2ARestController {

    private static final Logger LOGGER = LoggerFactory.getLogger(A2ARestController.class);
    private static final String DEFAULT_TENANT = "";

    private final RestHandler restHandler;

    public A2ARestController(RestHandler restHandler) {
        this.restHandler = restHandler;
    }

    @GetMapping("/.well-known/agent-card.json")
    public ResponseEntity<String> agentCard() {
        return toResponseEntity(restHandler.getAgentCard());
    }

    @PostMapping("/message:send")
    public ResponseEntity<String> sendMessage(@RequestBody String body, HttpServletRequest request) {
        return handle(request, SEND_MESSAGE_METHOD,
                context -> restHandler.sendMessage(context, DEFAULT_TENANT, body));
    }

    @GetMapping("/tasks/{taskId}")
    public ResponseEntity<String> getTask(@PathVariable String taskId,
            @RequestParam(required = false) Integer historyLength, HttpServletRequest request) {
        return handle(request, GET_TASK_METHOD,
                context -> restHandler.getTask(context, DEFAULT_TENANT, taskId, historyLength));
    }

    @GetMapping("/tasks")
    public ResponseEntity<String> listTasks(
            @RequestParam(required = false) String contextId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Integer pageSize,
            @RequestParam(required = false) String pageToken,
            @RequestParam(required = false) Integer historyLength,
            @RequestParam(required = false) String statusTimestampAfter,
            @RequestParam(required = false) Boolean includeArtifacts,
            HttpServletRequest request) {
        return handle(request, LIST_TASK_METHOD,
                context -> restHandler.listTasks(context, DEFAULT_TENANT, contextId, status, pageSize,
                        pageToken, historyLength, statusTimestampAfter, includeArtifacts));
    }

    @PostMapping("/tasks/{taskId}:cancel")
    public ResponseEntity<String> cancelTask(@PathVariable String taskId,
            @RequestBody(required = false) String body, HttpServletRequest request) {
        return handle(request, CANCEL_TASK_METHOD,
                context -> restHandler.cancelTask(context, DEFAULT_TENANT, body, taskId));
    }

    private ResponseEntity<String> handle(HttpServletRequest request, String method,
            Function<ServerCallContext, HTTPRestResponse> operation) {
        HTTPRestResponse response;
        try {
            response = operation.apply(createCallContext(request, method));
        } catch (A2AError error) {
            response = restHandler.createErrorResponse(error);
        } catch (RuntimeException e) {
            LOGGER.error("Internal error while processing {}", method, e);
            response = restHandler.createErrorResponse(new InternalError("Internal error"));
        }
        return toResponseEntity(response);
    }

    /** Builds the request context the SDK passes down to the agent executor. */
    private static ServerCallContext createCallContext(HttpServletRequest request, String method) {
        Map<String, String> headers = new HashMap<>();
        Collections.list(request.getHeaderNames())
                .forEach(name -> headers.put(name, request.getHeader(name)));

        Map<String, Object> state = new HashMap<>();
        state.put(HEADERS_KEY, headers);
        state.put(METHOD_NAME_KEY, method);
        state.put(TENANT_KEY, DEFAULT_TENANT);
        state.put(TRANSPORT_KEY, TransportProtocol.HTTP_JSON);

        return new ServerCallContext(UnauthenticatedUser.INSTANCE, state,
                A2AExtensions.getRequestedExtensions(
                        Collections.list(request.getHeaders(A2AHeaders.A2A_EXTENSIONS))),
                request.getHeader(A2AHeaders.A2A_VERSION));
    }

    private static ResponseEntity<String> toResponseEntity(HTTPRestResponse response) {
        return ResponseEntity.status(response.getStatusCode())
                .header(HttpHeaders.CONTENT_TYPE, response.getContentType())
                .headers(httpHeaders -> response.getHeaders().forEach(httpHeaders::add))
                .body(response.getBody());
    }
}
