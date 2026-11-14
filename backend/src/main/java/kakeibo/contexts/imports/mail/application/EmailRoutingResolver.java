package kakeibo.contexts.imports.mail.application;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/**
 * Resolves destination mailbox routes from normalized delivery evidence produced by the mailbox
 * adapter.
 *
 * <p>In forwarded email chains, Google prepends an outer {@code Delivered-To} header for the target
 * forwarding address while retaining the original recipient's {@code Delivered-To} header. This
 * resolver verifies that the expected forwarding alias is present among the delivery recipients.
 */
public final class EmailRoutingResolver {

    /**
     * Resolves the route by checking if the expected forwarding recipient is present in the delivery
     * recipient list.
     *
     * @param normalizedDeliveryRecipients list of normalized Delivered-To email addresses
     * @param expectedRecipient the user's expected forwarding alias address
     * @return {@link Optional} containing the matched normalized address, or empty if not present
     */
    public Optional<String> resolve(
            List<String> normalizedDeliveryRecipients, String expectedRecipient) {
        if (normalizedDeliveryRecipients == null
                || expectedRecipient == null
                || expectedRecipient.isBlank()) {
            return Optional.empty();
        }
        String target = expectedRecipient.trim().toLowerCase(Locale.ROOT);
        return normalizedDeliveryRecipients.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(r -> r.trim().toLowerCase(Locale.ROOT))
                .filter(target::equals)
                .findFirst();
    }

    /**
     * Returns the primary delivery alias (the first/outermost Delivered-To recipient) when present.
     *
     * @param normalizedDeliveryRecipients list of normalized Delivered-To email addresses
     * @return {@link Optional} containing the outermost delivery address, or empty if none
     */
    public Optional<String> resolve(List<String> normalizedDeliveryRecipients) {
        if (normalizedDeliveryRecipients == null || normalizedDeliveryRecipients.isEmpty()) {
            return Optional.empty();
        }
        for (String recipient : normalizedDeliveryRecipients) {
            if (recipient != null && !recipient.isBlank()) {
                return Optional.of(recipient.trim().toLowerCase(Locale.ROOT));
            }
        }
        return Optional.empty();
    }

    /**
     * Checks whether the expected recipient is present in the delivery recipient list.
     *
     * @param normalizedDeliveryRecipients list of normalized Delivered-To email addresses
     * @param expectedRecipient the user's expected forwarding alias address
     * @return true if the expected recipient is found, false otherwise
     */
    public boolean matches(List<String> normalizedDeliveryRecipients, String expectedRecipient) {
        return resolve(normalizedDeliveryRecipients, expectedRecipient).isPresent();
    }
}
