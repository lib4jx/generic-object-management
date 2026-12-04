package com.msm.core.objects.integration.data.outh2;

import com.msm.core.commons.Utils;
import com.msm.core.objects.integration.auth.enums.AuthProviderEnum;
import com.msm.core.objects.integration.data.AuthProviderProperties;
import com.msm.core.objects.integration.data.TimeoutProperties;

import java.util.Map;

/**
 * Timeouts of the token call of an {@code oauth2-credentials} or {@code oauth2-password} connector, keys
 * {@code auth.properties.connect-timeout-ms} and {@code auth.properties.read-timeout-ms}. They bound each attempt of
 * the token call only; the connector's own {@code timeout} block bounds the partner call.
 */
public interface OAuth2TokenTimeouts {

    long DEFAULT_CONNECT_TIMEOUT_MS = 5_000;
    long DEFAULT_READ_TIMEOUT_MS = 10_000;

    long getConnectTimeoutMs();

    long getReadTimeoutMs();

    default TimeoutProperties toTimeoutProperties() {
        TimeoutProperties timeout = new TimeoutProperties();
        timeout.setConnectMs(getConnectTimeoutMs());
        timeout.setReadMs(getReadTimeoutMs());
        return timeout;
    }

    /** The token call timeouts of {@code auth}, defaults when not set; null when the provider fetches no OAuth2 token. */
    static OAuth2TokenTimeouts of(AuthProviderProperties auth) {
        if (auth == null) {
            return null;
        }
        final Map<String, Object> properties = Utils.O.defaultIfNull(auth.getProperties(), Map.of());
        if (AuthProviderEnum.OAUTH2_CLIENT_CREDENTIALS.getName().equals(auth.getProvider())) {
            return Utils.O.convertObject(properties, OAuth2Properties.class);
        }
        if (AuthProviderEnum.OAUTH2_PASSWORD.getName().equals(auth.getProvider())) {
            return Utils.O.convertObject(properties, OAuth2PasswordProperties.class);
        }
        return null;
    }
}
