package kakeibo.contexts.imports.mail.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

class EmailRoutingResolverTest {

    private final EmailRoutingResolver resolver = new EmailRoutingResolver();

    @Test
    @DisplayName("Matches expected forwarding alias when multi-hop Delivered-To headers exist")
    void matchesForwardedMultiHopDeliveredTo() {
        List<String> recipients =
                List.of("kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com", "user@example.com");

        assertThat(resolver.matches(recipients, "kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com")).isTrue();

        assertThat(resolver.resolve(recipients, "kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com"))
                .contains("kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com");
    }

    @Test
    @DisplayName("Performs case-insensitive matching for delivery recipients")
    void caseInsensitiveMatching() {
        List<String> recipients = List.of("KAKEIBO.DEV+ABCDEFGHJKMNPQRSTVWZ@GMAIL.COM");

        assertThat(resolver.matches(recipients, "kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com")).isTrue();
    }

    @Test
    @DisplayName("Rejects when expected forwarding alias is not present")
    void rejectsNonMatchingRecipient() {
        List<String> recipients = List.of("kakeibo.dev+differentalias@gmail.com", "other@example.com");

        assertThat(resolver.matches(recipients, "kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com"))
                .isFalse();
    }

    @Test
    @DisplayName("Handles empty and null recipient collections gracefully")
    void handlesEmptyAndNull() {
        assertThat(resolver.matches(null, "kakeibo.dev+alias@gmail.com")).isFalse();
        assertThat(resolver.matches(List.of(), "kakeibo.dev+alias@gmail.com")).isFalse();
        assertThat(resolver.matches(List.of("kakeibo.dev+alias@gmail.com"), null)).isFalse();
        assertThat(resolver.matches(List.of("kakeibo.dev+alias@gmail.com"), "  ")).isFalse();
    }

    @Test
    @DisplayName("Resolves primary outermost delivery recipient")
    void resolvesPrimaryRecipient() {
        List<String> recipients =
                List.of("kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com", "user@example.com");

        assertThat(resolver.resolve(recipients)).contains("kakeibo.dev+abcdefghjkmnpqrstvwz@gmail.com");
    }
}
