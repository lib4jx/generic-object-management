package com.msm.core.objects.boot;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.msm.core.objects.MsmAutoConfiguration;
import com.msm.core.objects.dataexchange.exports.config.ExportConfigLoader;
import com.msm.core.objects.dataexchange.imports.config.ImportConfigLoader;
import com.msm.core.objects.lock.DistributedLockAutoConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.boot.EnvironmentPostProcessor;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.context.annotation.ImportCandidates;
import org.springframework.boot.jackson2.autoconfigure.Jackson2AutoConfiguration;
import org.springframework.boot.restclient.autoconfigure.RestClientAutoConfiguration;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.io.support.SpringFactoriesLoader;
import org.springframework.web.client.RestClient;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Boot 4 moved the auto-configurations GOM relies on into separate modules and changed the
 * {@code EnvironmentPostProcessor} package. A missing module or a stale registration only shows up when a service
 * starts, so these tests check that what GOM declares still provides the beans and registrations it needs.
 */
class Boot4AutoConfigurationTest {

    @Test
    void jackson2ModuleProvidesTheObjectMapperInjectedByIntegrationLoggingAspect() {
        // Arrange
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(Jackson2AutoConfiguration.class));

        // Act / Assert
        runner.run(context -> assertThat(context).hasSingleBean(ObjectMapper.class));
    }

    @Test
    void restClientModuleProvidesTheRestClientBuilder() {
        // Arrange
        ApplicationContextRunner runner = new ApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(RestClientAutoConfiguration.class));

        // Act / Assert
        runner.run(context -> assertThat(context).hasSingleBean(RestClient.Builder.class));
    }

    @Test
    void configLoadersAreRegisteredUnderTheBoot4EnvironmentPostProcessorKey() {
        // Arrange
        SpringFactoriesLoader loader = SpringFactoriesLoader.forDefaultResourceLocation(getClass().getClassLoader());

        // Act: Boot's own processors need constructor arguments; skip them, only GOM's loaders matter here
        List<EnvironmentPostProcessor> processors = loader.load(EnvironmentPostProcessor.class, null,
                SpringFactoriesLoader.FailureHandler.handleMessage((message, failure) -> { }));

        // Assert
        assertThat(processors).hasAtLeastOneElementOfType(ImportConfigLoader.class);
        assertThat(processors).hasAtLeastOneElementOfType(ExportConfigLoader.class);
    }

    @Test
    void autoConfigurationImportsListBothGomAutoConfigurations() {
        // Arrange / Act
        List<String> candidates = ImportCandidates.load(AutoConfiguration.class, getClass().getClassLoader())
                .getCandidates();

        // Assert
        assertThat(candidates).contains(
                MsmAutoConfiguration.class.getName(),
                DistributedLockAutoConfiguration.class.getName());
    }
}
