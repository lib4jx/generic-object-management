package com.msm.core.objects.integration;

import com.msm.core.objects.config.IntegrationProperties;
import com.msm.core.objects.integration.data.AuthProviderProperties;
import com.msm.core.objects.integration.data.ConnectorProperties;
import com.msm.core.objects.integration.data.TimeoutProperties;
import com.msm.core.objects.integration.factory.RestClientFactory;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.web.client.RestClient;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Token call clients: one per OAuth2 connector with its auth timeouts, defaults 5 s / 10 s. */
class TokenRequestClientRegistryTest {

    private static final long DEFAULT_CONNECT_MS = 5_000L;
    private static final long DEFAULT_READ_MS = 10_000L;

    private final RestClientFactory factory = mock(RestClientFactory.class);
    private final IntegrationProperties properties = new IntegrationProperties();

    private void connector(String name, String provider, Map<String, String> authProperties) {
        AuthProviderProperties auth = new AuthProviderProperties();
        auth.setProvider(provider);
        auth.setProperties(authProperties);
        ConnectorProperties connector = new ConnectorProperties();
        connector.setAuth(auth);
        properties.getConnectors().put(name, connector);
    }

    private List<TimeoutProperties> timeoutsBuilt(int count) {
        ArgumentCaptor<TimeoutProperties> timeouts = ArgumentCaptor.forClass(TimeoutProperties.class);
        verify(factory, times(count)).createWithTimeout(timeouts.capture());
        return timeouts.getAllValues();
    }

    private static TimeoutProperties timeout(long connectMs, long readMs) {
        TimeoutProperties timeout = new TimeoutProperties();
        timeout.setConnectMs(connectMs);
        timeout.setReadMs(readMs);
        return timeout;
    }

    @Test
    void oauth2ConnectorsHaveTheirOwnClientWithTheirAuthTimeouts() {
        // Arrange
        connector("bip", "oauth2-credentials", Map.of("token-url", "https://idcs/token",
                "connect-timeout-ms", "2000", "read-timeout-ms", "4000"));
        connector("wms", "oauth2-password", Map.of("token-url", "https://wms/token"));
        when(factory.createWithTimeout(any())).thenAnswer(invocation -> mock(RestClient.class));

        // Act
        TokenRequestClientRegistry registry = new TokenRequestClientRegistry(properties, factory);

        // Assert
        assertThat(registry.get("bip")).isInstanceOf(DefaultRequestClient.class)
                .isNotSameAs(registry.get("wms")).isNotSameAs(registry.get(null));
        assertThat(registry.get("bip")).isSameAs(registry.get("bip"));
        assertThat(timeoutsBuilt(3)).containsExactlyInAnyOrder(
                timeout(DEFAULT_CONNECT_MS, DEFAULT_READ_MS),
                timeout(2_000L, 4_000L),
                timeout(DEFAULT_CONNECT_MS, DEFAULT_READ_MS));
    }

    @Test
    void connectorWithoutOAuth2OrUnknownUsesTheDefaultTimeouts() {
        // Arrange
        connector("sms", "basic-password", Map.of("username", "u"));
        properties.getConnectors().put("plain", new ConnectorProperties());
        when(factory.createWithTimeout(any())).thenAnswer(invocation -> mock(RestClient.class));

        // Act
        TokenRequestClientRegistry registry = new TokenRequestClientRegistry(properties, factory);

        // Assert
        RequestClient defaultClient = registry.get(null);
        assertThat(registry.get("sms")).isSameAs(defaultClient);
        assertThat(registry.get("plain")).isSameAs(defaultClient);
        assertThat(registry.get("unknown")).isSameAs(defaultClient);
        assertThat(timeoutsBuilt(1)).containsExactly(timeout(DEFAULT_CONNECT_MS, DEFAULT_READ_MS));
    }

    @Test
    void singleClientRegistryUsesItForEveryConnector() {
        // Arrange
        RequestClient client = mock(RequestClient.class);

        // Act
        TokenRequestClientRegistry registry = new TokenRequestClientRegistry(client);

        // Assert
        assertThat(registry.get("bip")).isSameAs(client);
        assertThat(registry.get(null)).isSameAs(client);
    }
}
