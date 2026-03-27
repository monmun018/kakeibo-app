package com.example.kakeibo.api.controller;

import com.example.kakeibo.contexts.identity.application.IdentityHealthApplicationService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final IdentityHealthApplicationService identityHealthApplicationService;

    public HealthController(IdentityHealthApplicationService identityHealthApplicationService) {
        this.identityHealthApplicationService = identityHealthApplicationService;
    }

    @GetMapping("/health/db")
    public HealthResponse dbHealth() {
        long userCount = identityHealthApplicationService.countUsers();
        return new HealthResponse("ok", userCount);
    }

    public record HealthResponse(String status, long userCount) {}
}
