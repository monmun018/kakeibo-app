package kakeibo.contexts.imports.mail.application.port;

/** Result of determining whether a mail provider owns a message. */
public record ProviderProbeResult(String provider, boolean supported) {}
