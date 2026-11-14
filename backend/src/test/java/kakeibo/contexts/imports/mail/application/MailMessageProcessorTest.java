package kakeibo.contexts.imports.mail.application;
import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.Currency;
import java.util.List;
import java.util.Map;
import kakeibo.contexts.imports.mail.application.port.ExternalEmail;
import kakeibo.contexts.imports.mail.application.port.MailImportProvider;
import kakeibo.contexts.imports.mail.application.port.Parsed;
import kakeibo.contexts.imports.mail.application.port.ProviderProbeResult;
import kakeibo.contexts.imports.mail.application.port.ProviderProcessingResult;
import kakeibo.contexts.imports.mail.application.port.UnsupportedMessageType;
import org.junit.jupiter.api.Test;

class MailMessageProcessorTest {

    @Test
    void processesWithTheFirstProviderThatSupportsTheMessage() {
        ExternalEmail email = email();
        Parsed firstSupportedResult = parsed("FIRST");
        Parsed laterSupportedResult = parsed("LATER");

        ProviderProcessingResult result =
                new MailMessageProcessor(
                                List.of(
                                        provider(false, parsed("UNSUPPORTED")),
                                        provider(true, firstSupportedResult),
                                        provider(true, laterSupportedResult)))
                        .process(email);

        assertThat(result).isSameAs(firstSupportedResult);
    }

    @Test
    void returnsUnsupportedWhenNoProviderSupportsTheMessage() {
        ProviderProcessingResult result =
                new MailMessageProcessor(List.of(provider(false, parsed("IGNORED")))).process(email());

        assertThat(result).isInstanceOf(UnsupportedMessageType.class);
    }

    private static MailImportProvider provider(boolean supported, ProviderProcessingResult result) {
        return new MailImportProvider() {
            @Override
            public ProviderProbeResult probe(ExternalEmail email) {
                return new ProviderProbeResult("TEST", supported);
            }

            @Override
            public ProviderProcessingResult process(ExternalEmail email) {
                return result;
            }
        };
    }

    private static ExternalEmail email() {
        return new ExternalEmail(
                "message-id",
                OffsetDateTime.parse("2026-08-12T00:00:00Z"),
                List.of("alias@example.com"),
                null,
                "fingerprint",
                "subject",
                "body",
                null);
    }

    private static Parsed parsed(String provider) {
        OffsetDateTime occurredAt = OffsetDateTime.parse("2026-08-12T00:00:00Z");
        return new Parsed(
                provider,
                "PURCHASE",
                "transaction-id",
                new BigDecimal("100"),
                Currency.getInstance("JPY"),
                occurredAt,
                occurredAt.toLocalDate(),
                "Merchant",
                "CARD",
                Map.of(),
                null,
                "posted");
    }
}
