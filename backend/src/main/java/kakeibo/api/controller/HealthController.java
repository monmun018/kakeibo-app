package kakeibo.api.controller;

import kakeibo.contexts.identity.profile.application.IdentityHealthQueryService;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/** REST boundary exposing database connectivity and identity store health checks. */
@RestController
public class HealthController {

    private final IdentityHealthQueryService identityHealthQueryService;

    /** Creates the health controller backed by {@code identityHealthQueryService}. */
    public HealthController(IdentityHealthQueryService identityHealthQueryService) {
        this.identityHealthQueryService = identityHealthQueryService;
    }

    /** Queries the identity store and returns {@code ok} status together with the current user count. */
    @GetMapping("/health/db")
    public HealthResponse dbHealth() {
        long userCount = identityHealthQueryService.countUsers();
        return new HealthResponse("ok", userCount);
    }

    /** Health-check response payload carrying database status and total registered user count. */
    public record HealthResponse(String status, long userCount) {}
}
