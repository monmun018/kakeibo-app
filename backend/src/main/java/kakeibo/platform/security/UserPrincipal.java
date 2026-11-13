package kakeibo.platform.security;

import java.util.UUID;

/** Authenticated user identity principal extracted from a verified access token. */
public record UserPrincipal(UUID id, String email, String role) {}
