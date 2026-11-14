package kakeibo.contexts.imports.mail.infrastructure.provider.mercari;

import kakeibo.contexts.imports.mail.application.port.AuthenticityFailed;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.ProviderProbeResult;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import org.springframework.stereotype.Component;

/**
 * Infrastructure adapter that authenticates Mercari messages before their transaction layout is
 * read.
 */
@Component
public final class MercariProviderAdapter implements MailImportProvider {
    private final MercariAuthenticityPolicy authenticityPolicy;
    private final MercariMessageParser parser;

    /** Creates the strict Mercari adapter with its fixed trust policy and notification parser. */
    public MercariProviderAdapter() {
        this(new MercariAuthenticityPolicy(), new MercariMessageParser());
    }

    MercariProviderAdapter(
            MercariAuthenticityPolicy authenticityPolicy, MercariMessageParser parser) {
        this.authenticityPolicy = authenticityPolicy;
        this.parser = parser;
    }

    /** {@inheritDoc} */
    @Override
    public ProviderProbeResult probe(ExternalEmail email) {
        return new ProviderProbeResult("MERCARI", authenticityPolicy.hasAllowedFrom(email));
    }

    /** {@inheritDoc} */
    @Override
    public ProviderProcessingResult process(ExternalEmail email) {
        if (!authenticityPolicy.isTrusted(email)) return new AuthenticityFailed();
        return parser.parse(email);
    }
}
