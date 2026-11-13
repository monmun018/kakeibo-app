package kakeibo.api.error;

import java.util.Map;

/** Structured API error payload containing a machine-readable code, message, and optional details. */
public record ApiError(String code, String message, Map<String, Object> details) {}
