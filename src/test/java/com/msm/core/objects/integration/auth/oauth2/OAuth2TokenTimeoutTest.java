package com.msm.core.objects.integration.auth.oauth2;

import com.auth0.jwt.JWT;
import com.auth0.jwt.algorithms.Algorithm;
import com.msm.core.objects.cache.RedisCacheOperator;
import com.msm.core.objects.config.IntegrationProperties;
import com.msm.core.objects.integration.TokenRequestClientRegistry;
import com.msm.core.objects.integration.auth.oauth2.password.CachedOAuth2PasswordTokenProvider;
import com.msm.core.objects.integration.context.HttpRequestContext;
import com.msm.core.objects.integration.data.AuthProviderProperties;
import com.msm.core.objects.integration.data.ConnectorProperties;
import com.msm.core.objects.integration.factory.RestClientFactory;
import com.msm.core.objects.integration.retry.RetryExecutor;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;
import java.util.function.Supplier;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.Mockito.mock;

/** The token call of both OAuth2 providers ends at the connector's {@code auth.properties.read-timeout-ms}. */
class OAuth2TokenTimeoutTest {

    private static final String CONNECTOR = "bip";
    private static final long READ_TIMEOUT_MS = 300;
    private static final long SLOW_ANSWER_MS = 3_000;
    private static final long ONE_HOUR_SECONDS = 3600;

    private HttpServer server;
    private final IntegrationProperties integrationProperties = new IntegrationProperties();
    private final RedisCacheOperator redisCacheOperator = mock(RedisCacheOperator.class);
    /** One attempt: the test measures the timeout of a single token call. */
    private final RetryExecutor retryExecutor = new RetryExecutor() {
        @Override
        public <T> T execute(HttpRequestContext context, Supplier<T> supplier) {
            return supplier.get();
        }
    };

    @BeforeEach
    void startServer() throws IOException {
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.createContext("/fast", exchange -> answer(exchange, "{\"access_token\":\"" + jwt() + "\"}"));
        server.createContext("/slow", exchange -> {
            try {
                Thread.sleep(SLOW_ANSWER_MS);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            }
            answer(exchange, "{}");
        });
        server.start();
    }

    @AfterEach
    void stopServer() {
        server.stop(0);
    }

    private void answer(HttpExchange exchange, String body) throws IOException {
        byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().add("Content-Type", "application/json");
        exchange.sendResponseHeaders(200, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }

    private static String jwt() {
        return JWT.create().withSubject("client-1").withExpiresAt(Instant.now().plusSeconds(ONE_HOUR_SECONDS))
                .sign(Algorithm.HMAC256("test-only"));
    }

    private void connector(String provider, String path) {
        Map<String, String> raw = new HashMap<>();
        raw.put("token-url", "http://" + server.getAddress().getHostString() + ":" + server.getAddress().getPort() + path);
        raw.put("client-id", "client-1");
        raw.put("client-secret", "secret");
        raw.put("username", "user");
        raw.put("password", "pass");
        raw.put("access-token-path", "access_token");
        raw.put("read-timeout-ms", String.valueOf(READ_TIMEOUT_MS));
        AuthProviderProperties auth = new AuthProviderProperties();
        auth.setProvider(provider);
        auth.setProperties(raw);
        ConnectorProperties connectorProperties = new ConnectorProperties();
        connectorProperties.setAuth(auth);
        integrationProperties.getConnectors().put(CONNECTOR, connectorProperties);
    }

    private TokenRequestClientRegistry registry() {
        return new TokenRequestClientRegistry(integrationProperties, new RestClientFactory(RestClient.builder()));
    }

    private HttpRequestContext context() {
        return HttpRequestContext.builder().connectorName(CONNECTOR).build();
    }

    @Test
    void clientCredentialsTokenUrlAnsweringInTimeGivesTheToken() {
        // Arrange
        connector("oauth2-credentials", "/fast");
        CachedOAuth2TokenProvider provider = new CachedOAuth2TokenProvider(registry(), retryExecutor,
                integrationProperties, redisCacheOperator);

        // Act
        String token = provider.getToken(context());

        // Assert
        assertThat(token).isNotBlank();
    }

    @Test
    void clientCredentialsTokenUrlNotAnsweringEndsAtTheReadTimeout() {
        // Arrange
        connector("oauth2-credentials", "/slow");
        CachedOAuth2TokenProvider provider = new CachedOAuth2TokenProvider(registry(), retryExecutor,
                integrationProperties, redisCacheOperator);
        long start = System.nanoTime();

        // Act
        ResourceAccessException error = catchThrowableOfType(ResourceAccessException.class, () -> provider.getToken(context()));

        // Assert
        assertThat(error.getCause()).isInstanceOf(HttpTimeoutException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(SLOW_ANSWER_MS));
    }

    @Test
    void passwordTokenUrlNotAnsweringEndsAtTheReadTimeout() {
        // Arrange
        connector("oauth2-password", "/slow");
        CachedOAuth2PasswordTokenProvider provider = new CachedOAuth2PasswordTokenProvider(registry(), retryExecutor,
                integrationProperties, redisCacheOperator);
        long start = System.nanoTime();

        // Act
        ResourceAccessException error = catchThrowableOfType(ResourceAccessException.class, () -> provider.getToken(context()));

        // Assert
        assertThat(error.getCause()).isInstanceOf(HttpTimeoutException.class);
        assertThat(Duration.ofNanos(System.nanoTime() - start)).isLessThan(Duration.ofMillis(SLOW_ANSWER_MS));
    }
}
