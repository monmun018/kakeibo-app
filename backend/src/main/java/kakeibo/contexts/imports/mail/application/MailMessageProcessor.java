package kakeibo.contexts.imports.mail.application;

import java.util.List;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;
import org.springframework.stereotype.Component;

/** Selects the first supporting Mail provider and processes one fetched message. */
@Component
public final class MailMessageProcessor {
    private final List<MailImportProvider> providers;

    /** Creates the independently testable provider-selection stage in configured provider order. */
    public MailMessageProcessor(List<MailImportProvider> providers) {
        this.providers = providers;
    }

    /** Processes one message with the first provider whose probe accepts it. */
    public ProviderProcessingResult process(ExternalEmail email) {
        return providers.stream()
                .filter(provider -> provider.probe(email).supported())
                .findFirst()
                .map(provider -> provider.process(email))
                .orElseGet(UnsupportedMessageType::new);
    }
}
