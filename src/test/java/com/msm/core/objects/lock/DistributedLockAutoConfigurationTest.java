package com.msm.core.objects.lock;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.FilteredClassLoader;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.integration.redis.util.RedisLockRegistry;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/** The lock bean exists only with spring-integration-redis, and needs a key prefix per service. */
class DistributedLockAutoConfigurationTest {

    private final ApplicationContextRunner runner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(DistributedLockAutoConfiguration.class))
            .withBean(RedisConnectionFactory.class, () -> mock(RedisConnectionFactory.class));

    @Test
    void registryKeyGivesTheLockService() {
        runner.withPropertyValues("objects.lock.registry-key=order-service")
                .run(context -> assertThat(context).hasSingleBean(DistributedLockService.class));
    }

    @Test
    void applicationNameIsTheDefaultRegistryKey() {
        runner.withPropertyValues("spring.application.name=msm-user-service")
                .run(context -> assertThat(context).hasSingleBean(DistributedLockService.class));
    }

    @Test
    void noRegistryKeyStopsTheStartup() {
        runner.run(context -> assertThat(context).hasFailed().getFailure()
                .rootCause().hasMessageContaining("objects.lock.registry-key"));
    }

    @Test
    void expireAfterNotPositiveStopsTheStartup() {
        runner.withPropertyValues("objects.lock.registry-key=order-service", "objects.lock.expire-after-ms=0")
                .run(context -> assertThat(context).hasFailed().getFailure()
                        .rootCause().hasMessageContaining("objects.lock.expire-after-ms must be > 0"));
    }

    @Test
    void withoutSpringIntegrationRedisThereIsNoLock() {
        runner.withClassLoader(new FilteredClassLoader(RedisLockRegistry.class))
                .withPropertyValues("objects.lock.registry-key=order-service")
                .run(context -> assertThat(context).hasNotFailed().doesNotHaveBean(DistributedLockService.class));
    }
}
