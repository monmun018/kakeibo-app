package kakeibo.contexts.receipt.infrastructure;

import kakeibo.sharedkernel.application.UnprocessableException;
import lombok.Getter;

@Getter
public class ReceiptProcessingException extends UnprocessableException {

  private final String stage;
  private final String errorCode;

  public ReceiptProcessingException(String message, String stage, String errorCode) {
    super(message);
    this.stage = stage;
    this.errorCode = errorCode;
  }
}
