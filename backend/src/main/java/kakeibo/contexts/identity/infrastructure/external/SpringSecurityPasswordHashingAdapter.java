package kakeibo.contexts.identity.infrastructure.external;

import kakeibo.contexts.identity.application.port.PasswordHashingPort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;

@Component
public class SpringSecurityPasswordHashingAdapter implements PasswordHashingPort {

  private final PasswordEncoder passwordEncoder;

  public SpringSecurityPasswordHashingAdapter(PasswordEncoder passwordEncoder) {
    this.passwordEncoder = passwordEncoder;
  }

  @Override
  public String hash(String rawPassword) {
    return passwordEncoder.encode(rawPassword);
  }

  @Override
  public boolean matches(String rawPassword, String encodedPassword) {
    return passwordEncoder.matches(rawPassword, encodedPassword);
  }
}
