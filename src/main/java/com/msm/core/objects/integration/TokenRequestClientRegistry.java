package com.msm.core.objects.integration;

import com.msm.core.objects.config.IntegrationProperties;
import com.msm.core.objects.integration.data.outh2.OAuth2Properties;
import com.msm.core.objects.integration.data.outh2.OAuth2TokenTimeouts;
import com.msm.core.objects.integration.factory.RestClientFactory;

import java.util.HashMap;
import java.util.Map;

/**
 * The {@link RequestClient} of the token call of each {@code oauth2-credentials} / {@code oauth2-password} connector,
 * built once at startup with the connector's {@code auth.properties.connect-timeout-ms} / {@code read-timeout-ms}
 * (defaults {@value OAuth2TokenTimeouts#DEFAULT_CONNECT_TIMEOUT_MS} / {@value OAuth2TokenTimeouts#DEFAULT_READ_TIMEOUT_MS}
 * ms). Before 2.8.1 the token call went through the shared {@code integrationRequestClient}, which has no timeout: a
 * token URL that never answered held the caller's thread for good. A connector not known at startup gets a client with
 * the default timeouts.
 */
public class TokenRequestClientRegistry {

    private final RequestClient defaultClient;
    private final Map<String, RequestClient> connectorClients;

    /** Every token call on {@code client}. */
    public TokenRequestClientRegistry(RequestClient client) {
        this.defaultClient = client;
        this.connectorClients = Map.of();
    }

    public TokenRequestClientRegistry(IntegrationProperties properties, RestClientFactory restClientFactory) {
        this.defaultClient = new DefaultRequestClient(restClientFactory.createWithTimeout(new OAuth2Properties().toTimeoutProperties()));
        Map<String, RequestClient> clients = new HashMap<>();
        properties.getConnectors().forEach((name, connector) -> {
            OAuth2TokenTimeouts timeouts = OAuth2TokenTimeouts.of(connector.getAuth());
            if (timeouts != null) {
                clients.put(name, new DefaultRequestClient(restClientFactory.createWithTimeout(timeouts.toTimeoutProperties())));
            }
        });
        this.connectorClients = Map.copyOf(clients);
    }

    public RequestClient get(String connectorName) {
        return connectorName == null ? defaultClient : connectorClients.getOrDefault(connectorName, defaultClient);
    }
}
