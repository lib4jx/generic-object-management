package com.msm.core.objects.config;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

class JsonMapperPreferenceCheckTest {

    @Test
    void jackson2PreferredWhenThePropertyIsJackson2() {
        // Arrange
        MockEnvironment environment = new MockEnvironment()
                .withProperty(JsonMapperPreferenceCheck.PREFERRED_JSON_MAPPER, "jackson2");

        // Act
        JsonMapperPreferenceCheck check = new JsonMapperPreferenceCheck(environment);

        // Assert
        assertThat(check.isJackson2Preferred()).isTrue();
    }

    @Test
    void notJackson2PreferredWhenThePropertyIsMissing() {
        // Arrange
        MockEnvironment environment = new MockEnvironment();

        // Act
        JsonMapperPreferenceCheck check = new JsonMapperPreferenceCheck(environment);

        // Assert
        assertThat(check.isJackson2Preferred()).isFalse();
        assertThatCode(check::afterPropertiesSet).doesNotThrowAnyException();
    }

    @Test
    void notJackson2PreferredWhenThePropertyIsJackson() {
        // Arrange
        MockEnvironment environment = new MockEnvironment()
                .withProperty(JsonMapperPreferenceCheck.PREFERRED_JSON_MAPPER, "jackson");

        // Act
        JsonMapperPreferenceCheck check = new JsonMapperPreferenceCheck(environment);

        // Assert
        assertThat(check.isJackson2Preferred()).isFalse();
    }
}
