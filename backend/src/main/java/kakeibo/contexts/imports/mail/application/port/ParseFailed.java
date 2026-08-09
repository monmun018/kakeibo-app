package kakeibo.contexts.imports.mail.application.port;

/** Indicates a supported provider template lacked required, safely parsed fields. */
public record ParseFailed() implements ProviderProcessingResult {}
