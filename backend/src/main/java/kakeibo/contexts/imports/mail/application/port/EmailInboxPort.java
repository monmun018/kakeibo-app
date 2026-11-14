package kakeibo.contexts.imports.mail.application.port;

import java.util.List;

/** Inward boundary for searching and reading bounded batches from the central mailbox. */
public interface EmailInboxPort {
    /** Searches a single page of messages matching the supplied alias and fixed window. */
    EmailPage search(EmailSearchRequest request);

    /** Searches while applying the current slice deadline to the underlying network request. */
    default EmailPage search(EmailSearchRequest request, EmailRequestControl control) {
        return search(request);
    }

    /** Loads pre-parse metadata for a bounded batch of external messages. */
    List<ExternalEmailMetadata> getMetadataBatch(List<String> externalMessageIds);

    /** Loads metadata while rechecking deadline and lease before each serialized request. */
    default List<ExternalEmailMetadata> getMetadataBatch(
            List<String> externalMessageIds, EmailRequestControl control) {
        return getMetadataBatch(externalMessageIds);
    }

    /** Loads decoded raw content for a bounded batch that passed metadata checks. */
    List<ExternalEmailFetchResult> getRawMessageBatch(List<String> externalMessageIds);

    /** Loads raw messages while rechecking deadline and lease before each serialized request. */
    default List<ExternalEmailFetchResult> getRawMessageBatch(
            List<String> externalMessageIds, EmailRequestControl control) {
        return getRawMessageBatch(externalMessageIds);
    }
}
