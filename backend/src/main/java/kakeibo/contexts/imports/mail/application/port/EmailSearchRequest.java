package kakeibo.contexts.imports.mail.application.port;

/** Page request for messages delivered to one active forwarding alias. */
public record EmailSearchRequest(String deliveredTo, ImportWindow window, String pageToken) {}
