package com.example.kakeibo.contexts.identity.application;

import com.example.kakeibo.contexts.identity.application.port.IdentityUserAccessPort;
import org.springframework.stereotype.Service;

@Service
public class IdentityHealthApplicationService {

    private final IdentityUserAccessPort identityUserAccessPort;

    public IdentityHealthApplicationService(IdentityUserAccessPort identityUserAccessPort) {
        this.identityUserAccessPort = identityUserAccessPort;
    }

    public long countUsers() {
        return identityUserAccessPort.countUsers();
    }
}
