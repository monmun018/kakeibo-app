package kakeibo.contexts.receipt.infrastructure.ocr;

import kakeibo.contexts.receipt.application.port.ReceiptOcrPort;

/** Marker used by Spring OCR implementation selection while retaining the application contract. */
public interface OcrProcessor extends ReceiptOcrPort {}
