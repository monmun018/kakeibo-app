package kakeibo.api.controller;

import kakeibo.contexts.identity.profile.application.IdentityHealthQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
public class HealthController {

    private final IdentityHealthQueryService identityHealthQueryService;

    public HealthController(IdentityHealthQueryService identityHealthQueryService) {
        this.identityHealthQueryService = identityHealthQueryService;
    }

    @GetMapping("/health/db")
    public HealthResponse dbHealth() {
        long userCount = identityHealthQueryService.countUsers();
        return new HealthResponse("ok", userCount);
    }

    public record HealthResponse(String status, long userCount) {}
}
