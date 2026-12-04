package com.msm.core.objects.lock;

import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.util.StringUtils;

/**
 * {@link DistributedLockService} for a service that has {@code spring-integration-redis} on its classpath. GOM
 * declares that library {@code compileOnly}: a service without it gets neither the lock nor Spring Integration.
 */
@AutoConfiguration
@ConditionalOnClass(name = "org.springframework.integration.redis.util.RedisLockRegistry")
@EnableConfigurationProperties(DistributedLockProperties.class)
public class DistributedLockAutoConfiguration {

    private static final String APPLICATION_NAME = "spring.application.name";

    @Bean
    @ConditionalOnMissingBean
    public DistributedLockService distributedLockService(RedisConnectionFactory connectionFactory,
                                                         DistributedLockProperties properties,
                                                         Environment environment) {
        return new RedisDistributedLockService(connectionFactory, registryKey(properties, environment),
                expireAfterMs(properties));
    }

    private String registryKey(DistributedLockProperties properties, Environment environment) {
        if (StringUtils.hasText(properties.getRegistryKey())) {
            return properties.getRegistryKey();
        }
        String applicationName = environment.getProperty(APPLICATION_NAME);
        if (StringUtils.hasText(applicationName)) {
            return applicationName;
        }
        throw new IllegalStateException("objects.lock.registry-key (or spring.application.name) is required for the "
                + "distributed lock: it keeps the Redis keys of two services apart");
    }

    private long expireAfterMs(DistributedLockProperties properties) {
        if (properties.getExpireAfterMs() <= 0) {
            throw new IllegalStateException("objects.lock.expire-after-ms must be > 0, got " + properties.getExpireAfterMs());
        }
        return properties.getExpireAfterMs();
    }
}
