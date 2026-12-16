package dev.devconf.venue.a2a;

import org.a2aproject.sdk.server.TransportMetadata;
import org.a2aproject.sdk.spec.TransportProtocol;

/**
 * Tells the SDK's AgentCard validator that the HTTP+JSON (REST) transport is served by
 * {@link A2ARestController}. Registered in {@code META-INF/services}.
 */
public class SpringRestTransportMetadata implements TransportMetadata {

    @Override
    public String getTransportProtocol() {
        return TransportProtocol.HTTP_JSON.asString();
    }
}
