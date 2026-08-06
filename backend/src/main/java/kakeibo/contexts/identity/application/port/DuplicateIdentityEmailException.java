package kakeibo.contexts.identity.application.port;

public class DuplicateIdentityEmailException extends RuntimeException {

  public DuplicateIdentityEmailException() {
    super("Identity email already exists");
  }
}
