package kakeibo.contexts.identity.application.port;

public interface PasswordHashingPort {

  String hash(String rawPassword);

  boolean matches(String rawPassword, String encodedPassword);
}
