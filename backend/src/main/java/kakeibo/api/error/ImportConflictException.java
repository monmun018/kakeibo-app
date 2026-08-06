package kakeibo.api.error;

public class ImportConflictException extends RuntimeException {
  public ImportConflictException(String message) {
    super(message);
  }
}
