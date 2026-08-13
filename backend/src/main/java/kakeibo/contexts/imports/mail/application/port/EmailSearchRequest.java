package kakeibo.contexts.imports.mail.application.port;

import kakeibo.contexts.imports.mail.domain.run.ImportWindow;

/** Page request for messages delivered to one active forwarding alias. */
public record EmailSearchRequest(String deliveredTo, ImportWindow window, String pageToken) {}
