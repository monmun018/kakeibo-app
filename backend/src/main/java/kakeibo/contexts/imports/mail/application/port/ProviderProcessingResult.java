package kakeibo.contexts.imports.mail.application.port;

/** Closed set of outcomes from processing an email for one supported provider. */
public sealed interface ProviderProcessingResult
    permits Parsed, AuthenticityFailed, UnsupportedMessageType, ParseFailed {}
