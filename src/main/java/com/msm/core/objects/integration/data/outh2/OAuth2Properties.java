package com.msm.core.objects.integration.data.outh2;

import lombok.Data;

import java.util.Map;

@Data
public class OAuth2Properties implements OAuth2TokenTimeouts {

    private String tokenUrl;

    private String clientId;

    private String clientSecret;

    private String grantType = "client_credentials";

    private String scope;

    /** {@code client_secret_post} (default) or {@code client_secret_basic}, see {@code OAuth2ClientAuthMethod}. */
    private String clientAuthMethod;

    private String accessTokenPath;

    private Map<String, String> headers;

    // optional
    private int maxAttempts = 3;
    private long waitDurationMs = 200;
    /** Longest wait to open the connection to the token URL, per attempt. */
    private long connectTimeoutMs = DEFAULT_CONNECT_TIMEOUT_MS;
    /** Longest wait for the token URL's answer, per attempt. */
    private long readTimeoutMs = DEFAULT_READ_TIMEOUT_MS;

    private boolean cacheToken = true;

    private long skewSeconds = 60;
    private boolean strictJsonMode = false;
}