package kakeibo.contexts.imports.mail.application.port;

/** Indicates provider authenticity checks failed before body parsing. */
public record AuthenticityFailed() implements ProviderProcessingResult {}
