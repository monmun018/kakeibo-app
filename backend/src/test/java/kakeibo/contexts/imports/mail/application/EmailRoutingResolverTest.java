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
        List.of("kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com", "quymao08101999@gmail.com");

    assertThat(resolver.matches(recipients, "kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com")).isTrue();

    assertThat(resolver.resolve(recipients, "kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com"))
        .contains("kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com");
  }

  @Test
  @DisplayName("Performs case-insensitive matching for delivery recipients")
  void caseInsensitiveMatching() {
    List<String> recipients = List.of("KAKEIBO.DEV+DZ3ZP6QQC3F6EYQBSXK5@GMAIL.COM");

    assertThat(resolver.matches(recipients, "kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com")).isTrue();
  }

  @Test
  @DisplayName("Rejects when expected forwarding alias is not present")
  void rejectsNonMatchingRecipient() {
    List<String> recipients = List.of("kakeibo.dev+differentalias@gmail.com", "other@example.com");

    assertThat(resolver.matches(recipients, "kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com"))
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
        List.of("kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com", "quymao08101999@gmail.com");

    assertThat(resolver.resolve(recipients)).contains("kakeibo.dev+dz3zp6qqc3f6eyqbsxk5@gmail.com");
  }
}
