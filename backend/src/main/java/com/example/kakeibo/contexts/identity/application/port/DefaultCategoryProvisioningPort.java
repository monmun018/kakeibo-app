package com.example.kakeibo.contexts.identity.application.port;

import java.util.UUID;

public interface DefaultCategoryProvisioningPort {

    void provisionDefaults(UUID userId, String localeTag);
}
