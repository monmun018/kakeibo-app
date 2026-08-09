package kakeibo.contexts.imports.mail.application.port;

import java.util.List;

/** A bounded page of external mailbox message identifiers. */
public record EmailPage(List<String> externalMessageIds, String nextPageToken) {}
