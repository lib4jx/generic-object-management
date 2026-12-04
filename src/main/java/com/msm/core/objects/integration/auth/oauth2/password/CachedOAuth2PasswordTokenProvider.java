package com.msm.core.objects.integration.auth.oauth2.password;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.msm.core.commons.Utils;
import com.msm.core.objects.cache.RedisCacheOperator;
import com.msm.core.objects.config.IntegrationProperties;
import com.msm.core.objects.integration.TokenRequestClientRegistry;
import com.msm.core.objects.integration.auth.RedisKeyGeneratorOptimized;
import com.msm.core.objects.integration.auth.common.TokenProvider;
import com.msm.core.objects.integration.context.HttpRequestContext;
import com.msm.core.objects.integration.data.ConnectorProperties;
import com.msm.core.objects.integration.data.outh2.OAuth2PasswordProperties;
import com.msm.core.objects.integration.data.outh2.OAuth2Token;
import com.msm.core.objects.integration.data.retry.RetryRequestConfig;
import com.msm.core.objects.integration.retry.RetryExecutor;
import com.msm.core.objects.utils.JsonPathUtil;
import com.msm.core.objects.utils.JwtUtils;
import com.msm.core.security.RequestContextHolder;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;

import java.time.Duration;
import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@Slf4j
@RequiredArgsConstructor
public class CachedOAuth2PasswordTokenProvider implements TokenProvider {
    /** Token call client per connector, with the {@code auth.properties} timeouts. */
    private final TokenRequestClientRegistry requestClients;
    private final RetryExecutor retryExecutor;
    private final IntegrationProperties integrationProperties;
    private final RedisCacheOperator redisCacheOperator;


    @Override
    public String supportProvider() {
        return "oauth2-password";
    }

    @Override
    public String getToken(HttpRequestContext ctx) {
        OAuth2PasswordProperties oAuth2Context = getOAuth2Properties(ctx);
        String keyCache = cacheKey(oAuth2Context);
        OAuth2Token auth2CacheToken = redisCacheOperator.get(keyCache, OAuth2Token.class);
        if (auth2CacheToken == null || JwtUtils.isTokenExpired(auth2CacheToken.getAccessToken()) || ctx.isForceReNewToken()) {
            auth2CacheToken = retryFetchToken(ctx, oAuth2Context);
            redisCacheOperator.set(keyCache, auth2CacheToken);
        }

        return auth2CacheToken.getAccessToken();
    }

    private OAuth2Token retryFetchToken(HttpRequestContext ctx, OAuth2PasswordProperties oAuth2Context) {
        HttpRequestContext authRequestContext = createAuthContext(ctx.getConnectorName(), oAuth2Context);
        try {
            return retryExecutor.execute(authRequestContext, () -> fetchToken(ctx.getConnectorName(), oAuth2Context));
        } catch (Exception ex) {
            ctx.addEvents(authRequestContext.getEvents());
            throw ex;
        }
    }

    private OAuth2Token fetchToken(String connectorName, OAuth2PasswordProperties oAuth2Context) {
        HttpHeaders headers = new HttpHeaders();
        Utils.CL.emptyIfNull(oAuth2Context.getHeaders()).forEach(headers::add);
        if(Utils.CL.isEmpty(oAuth2Context.getHeaders())) {
            headers.add(HttpHeaders.CONTENT_TYPE, MediaType.APPLICATION_JSON_VALUE);
        }

        Map<String, String> formBody = buildBody(oAuth2Context);
        Object response = requestClients.get(connectorName).post(
                oAuth2Context.getTokenUrl(),
                "",
                headers,
                oAuth2Context.isStrictJsonMode() ? toJson(formBody) : formBody,
                Object.class);

        String accessToken = parseToken(response, oAuth2Context);
        OAuth2Token token = new OAuth2Token();
        token.setAccessToken(accessToken);
        token.setCreatedAt(Instant.now());
        token.setExpiresIn(JwtUtils.getRemainingTimeMs(accessToken));

        return token;
    }

    private String parseToken(Object response, OAuth2PasswordProperties oAuth2Context) {
        Map<String, Object> objectMap = Utils.O.toMap(response);
        String accessTokenName = Utils.STR.defaultIfBlank(oAuth2Context.getAccessTokenPath(), () -> "token");
        return JsonPathUtil.extractValue(objectMap, accessTokenName);
    }

    private Map<String, String> buildBody(OAuth2PasswordProperties properties) {
        Map<String, String> formBody = new HashMap<>();
        formBody.put("username", properties.getUsername());
        formBody.put("password", properties.getPassword());
        return formBody;
    }

    private String toJson(Map<String, String> formBody) {
        try {
            return Utils.O.toJsonString(formBody);
        } catch (JsonProcessingException e) {
            log.error(e.getMessage(), e);
            return null;
        }
    }

    private HttpRequestContext createAuthContext(String connectorName, OAuth2PasswordProperties properties) {
        RetryRequestConfig config = new RetryRequestConfig();
        config.setMaxAttempts(properties.getMaxAttempts());
        config.setWaitDuration(Duration.ofMillis(properties.getWaitDurationMs()));
        return HttpRequestContext.builder()
                .connectorName(connectorName)
                .componentExecution(getClass().getSimpleName() + ".authenticate")
                .retryConfig(config)
                .build();
    }

    private OAuth2PasswordProperties getOAuth2Properties(HttpRequestContext ctx) {
        ConnectorProperties connectorProperties = integrationProperties.getConnectors().get(ctx.getConnectorName());
        OAuth2PasswordProperties oAuth2PasswordProperties = Utils.O.convertObject(connectorProperties.getAuth().getProperties(), OAuth2PasswordProperties.class);
        oAuth2PasswordProperties.setHeaders(connectorProperties.getAuth().getHeaders());
        return oAuth2PasswordProperties;
    }

    private String cacheKey(OAuth2PasswordProperties oAuth2Context) {
        return RequestContextHolder.getRequestContext().getTenantCode() + ":" + supportProvider() + ":" + RedisKeyGeneratorOptimized.generateUrlKey(oAuth2Context.getTokenUrl());
    }
}