package kakeibo.contexts.receipt.infrastructure.llm;

import kakeibo.contexts.receipt.application.port.ReceiptTextParserPort;

/**
 * Marker used by Spring parser selection while preserving the application-owned parser contract.
 */
public interface ReceiptTextParser extends ReceiptTextParserPort {}
