package com.example.kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThatNoException;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class BffSecretStartupValidatorTest {

    @Test
    void rejectsDefaultSecretInProduction() {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles("prod");

        BffSecretStartupValidator validator =
                new BffSecretStartupValidator(environment, "change-me-dev-bff-secret");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BFF_SHARED_SECRET");
    }

    @Test
    void allowsDevelopmentDefaultOutsideProduction() {
        BffSecretStartupValidator validator =
                new BffSecretStartupValidator(new MockEnvironment(), "change-me-dev-bff-secret");

        assertThatNoException().isThrownBy(validator::validate);
    }
}
