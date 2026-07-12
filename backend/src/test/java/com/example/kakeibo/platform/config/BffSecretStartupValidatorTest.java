package com.example.kakeibo.platform.config;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.Test;
import org.springframework.mock.env.MockEnvironment;

class BffSecretStartupValidatorTest {

    @Test
    void prodRejectsBlankSecret() {
        BffSecretStartupValidator validator = validator("prod", "   ");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BFF_SHARED_SECRET");
    }

    @Test
    void prodRejectsDevelopmentDefault() {
        BffSecretStartupValidator validator = validator("prod", "change-me-dev-bff-secret");

        assertThatThrownBy(validator::validate)
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("BFF_SHARED_SECRET");
    }

    @Test
    void prodAcceptsStrongSecret() {
        BffSecretStartupValidator validator = validator("prod", "strong-production-bff-secret");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    @Test
    void nonProdAcceptsDevelopmentDefault() {
        BffSecretStartupValidator validator = validator("dev", "change-me-dev-bff-secret");

        assertThatCode(validator::validate).doesNotThrowAnyException();
    }

    private BffSecretStartupValidator validator(String profile, String secret) {
        MockEnvironment environment = new MockEnvironment();
        environment.setActiveProfiles(profile);
        return new BffSecretStartupValidator(environment, secret);
    }
}
