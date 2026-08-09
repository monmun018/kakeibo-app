package kakeibo.contexts.imports.mail.application.port;

/** Indicates an authentic provider email has no supported transaction template. */
public record UnsupportedMessageType() implements ProviderProcessingResult {}
