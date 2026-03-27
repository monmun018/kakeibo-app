package com.example.kakeibo.platform.security;

import java.util.UUID;

public record UserPrincipal(UUID id, String email, String role) {}
