package kakeibo.contexts.imports.mail.application.port;

import java.net.URI;

/** Outbound port for executing automated Google forwarding verification confirmation requests. */
public interface GoogleVerificationClient {

    /**
     * Submits a confirmation HTTP request to Google's forwarding verification endpoint.
     *
     * @param verificationUri the trusted Google forwarding verification URI extracted from email
     * @return true if Google responded with confirmation success, false otherwise
     */
    boolean confirm(URI verificationUri);
}
