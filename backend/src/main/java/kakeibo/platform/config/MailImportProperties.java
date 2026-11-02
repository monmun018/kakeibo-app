package kakeibo.platform.config;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Owns the opt-in mailbox and OAuth configuration required by Mail Import. */
@Component
@ConfigurationProperties(prefix = "app.mail-import")
public class MailImportProperties {

  private static final Pattern HOST = Pattern.compile("(?i)^[a-z0-9](?:[a-z0-9.-]*[a-z0-9])?$");
  private static final int DEFAULT_FETCH_CONCURRENCY = 8;

  private boolean enabled;
  private int fetchConcurrency = DEFAULT_FETCH_CONCURRENCY;
  private String mailboxAddress = "";
  private String oauthClientId = "";
  private String oauthClientSecret = "";
  private String oauthRefreshToken = "";
  private List<String> verificationAllowedHosts = new ArrayList<>();

  public boolean isEnabled() {
    return enabled;
  }

  public void setEnabled(boolean enabled) {
    this.enabled = enabled;
  }

  public int getFetchConcurrency() {
    return fetchConcurrency;
  }

  public void setFetchConcurrency(int fetchConcurrency) {
    this.fetchConcurrency = fetchConcurrency <= 0 ? DEFAULT_FETCH_CONCURRENCY : fetchConcurrency;
  }

  public String getMailboxAddress() {
    return mailboxAddress;
  }

  public void setMailboxAddress(String mailboxAddress) {
    this.mailboxAddress = mailboxAddress;
  }

  public String getOauthClientId() {
    return oauthClientId;
  }

  public void setOauthClientId(String oauthClientId) {
    this.oauthClientId = oauthClientId;
  }

  public String getOauthClientSecret() {
    return oauthClientSecret;
  }

  public void setOauthClientSecret(String oauthClientSecret) {
    this.oauthClientSecret = oauthClientSecret;
  }

  public String getOauthRefreshToken() {
    return oauthRefreshToken;
  }

  public void setOauthRefreshToken(String oauthRefreshToken) {
    this.oauthRefreshToken = oauthRefreshToken;
  }

  public List<String> getVerificationAllowedHosts() {
    return verificationAllowedHosts;
  }

  public void setVerificationAllowedHosts(List<String> verificationAllowedHosts) {
    this.verificationAllowedHosts = new ArrayList<>(verificationAllowedHosts);
  }

  /** Rejects partial opt-in configuration before any mailbox adapter can start. */
  public void validateEnabledConfiguration() {
    if (!enabled) return;
    if (isBlank(mailboxAddress)
        || isBlank(oauthClientId)
        || isBlank(oauthClientSecret)
        || isBlank(oauthRefreshToken)
        || verificationAllowedHosts.isEmpty()
        || verificationAllowedHosts.stream()
            .anyMatch(host -> isBlank(host) || !HOST.matcher(host.trim()).matches())) {
      throw new IllegalStateException(
          "Mail Import is enabled but its secure configuration is incomplete");
    }
  }

  private boolean isBlank(String value) {
    return value == null || value.isBlank();
  }
}
