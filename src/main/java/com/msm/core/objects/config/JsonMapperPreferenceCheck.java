package com.msm.core.objects.config;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.env.Environment;

/**
 * Warns at start-up when the service does not keep HTTP JSON on Jackson 2.
 * <p>
 * Spring Boot 4 picks Jackson 3 for MVC, RestClient and Feign unless
 * {@code spring.http.converters.preferred-json-mapper} is {@code jackson2}. Jackson 3 orders POJO fields
 * alphabetically and ignores serializers written for Jackson 2, so responses change without any error.
 */
@Slf4j
@RequiredArgsConstructor
public class JsonMapperPreferenceCheck implements InitializingBean {

    static final String PREFERRED_JSON_MAPPER = "spring.http.converters.preferred-json-mapper";
    static final String JACKSON2 = "jackson2";

    private final Environment environment;

    @Override
    public void afterPropertiesSet() {
        if (!isJackson2Preferred()) {
            log.warn("{} is '{}', not '{}': HTTP JSON (MVC, RestClient, Feign) uses Jackson 3 and responses may "
                            + "change (field order, Jackson 2 serializers ignored). Set {}: {} in the service configuration",
                    PREFERRED_JSON_MAPPER, environment.getProperty(PREFERRED_JSON_MAPPER), JACKSON2,
                    PREFERRED_JSON_MAPPER, JACKSON2);
        }
    }

    boolean isJackson2Preferred() {
        return JACKSON2.equals(environment.getProperty(PREFERRED_JSON_MAPPER));
    }
}
