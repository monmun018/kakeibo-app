package kakeibo.contexts.imports.mail.application;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;

/** Resolves one route only from normalized delivery evidence produced by the mailbox adapter. */
public final class EmailRoutingResolver {

  /** Returns an alias only when exactly one normalized delivery recipient is present. */
  public Optional<String> resolve(List<String> normalizedDeliveryRecipients) {
    if (normalizedDeliveryRecipients == null) return Optional.empty();
    Set<String> aliases = new LinkedHashSet<>();
    for (String recipient : normalizedDeliveryRecipients) {
      if (recipient != null && !recipient.isBlank())
        aliases.add(recipient.trim().toLowerCase(Locale.ROOT));
    }
    return aliases.size() == 1 ? Optional.of(aliases.iterator().next()) : Optional.empty();
  }
}
