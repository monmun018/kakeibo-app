package kakeibo.contexts.imports.mail.application.port;

/** Inward provider boundary that keeps provider parsing outside the application core. */
public interface MailImportProvider {
    /** Identifies whether this provider owns an email without parsing its transaction body. */
    ProviderProbeResult probe(ExternalEmail email);

    /** Authenticates and parses a provider email into one approved outcome. */
    ProviderProcessingResult process(ExternalEmail email);
}
