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
    private static final int DEFAULT_QUOTA_UNITS_PER_MINUTE =
            5_400; // 90% of Gmail API's 6,000 quota units/minute per-user limit

    private boolean enabled;
    private int quotaUnitsPerMinute = DEFAULT_QUOTA_UNITS_PER_MINUTE;
    private String mailboxAddress = "";
    private String oauthClientId = "";
    private String oauthClientSecret = "";
    private String oauthRefreshToken = "";
    private List<String> verificationAllowedHosts = new ArrayList<>();
    private AiCategorization aiCategorization = new AiCategorization();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Returns the configured Gmail API quota units per minute budget for the central mailbox. */
    public int getQuotaUnitsPerMinute() {
        return quotaUnitsPerMinute;
    }

    /**
     * Sets the Gmail API quota units per minute budget, falling back to the safe default when
     * non-positive.
     */
    public void setQuotaUnitsPerMinute(int quotaUnitsPerMinute) {
        this.quotaUnitsPerMinute =
                quotaUnitsPerMinute <= 0 ? DEFAULT_QUOTA_UNITS_PER_MINUTE : quotaUnitsPerMinute;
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

    public AiCategorization getAiCategorization() {
        return aiCategorization;
    }

    public void setAiCategorization(AiCategorization aiCategorization) {
        this.aiCategorization =
                aiCategorization == null ? new AiCategorization() : aiCategorization;
    }

    /** Configuration for on-demand Gemini Decisions API category suggestions. */
    public static class AiCategorization {
        private static final String DEFAULT_ENDPOINT =
                "https://generativelanguage.googleapis.com/v1beta/decisions";
        private static final String DEFAULT_MODEL = "gemini-decision-2";
        private static final double DEFAULT_CONFIDENCE_THRESHOLD = 0.70d;
        private static final int DEFAULT_TIMEOUT_SECONDS = 30;
        private static final int DEFAULT_MAX_HISTORY_HINTS = 40;

        private boolean enabled = true;
        private String geminiApiKey = "";
        private String geminiEndpoint = DEFAULT_ENDPOINT;
        private String geminiModel = DEFAULT_MODEL;
        private double confidenceThreshold = DEFAULT_CONFIDENCE_THRESHOLD;
        private int timeoutSeconds = DEFAULT_TIMEOUT_SECONDS;
        private int maxHistoryHints = DEFAULT_MAX_HISTORY_HINTS;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public String getGeminiApiKey() {
            return geminiApiKey;
        }

        public void setGeminiApiKey(String geminiApiKey) {
            this.geminiApiKey = geminiApiKey == null ? "" : geminiApiKey;
        }

        public String getGeminiEndpoint() {
            return geminiEndpoint;
        }

        public void setGeminiEndpoint(String geminiEndpoint) {
            this.geminiEndpoint =
                    geminiEndpoint == null || geminiEndpoint.isBlank()
                            ? DEFAULT_ENDPOINT
                            : geminiEndpoint.trim();
        }

        public String getGeminiModel() {
            return geminiModel;
        }

        public void setGeminiModel(String geminiModel) {
            this.geminiModel =
                    geminiModel == null || geminiModel.isBlank() ? DEFAULT_MODEL : geminiModel.trim();
        }

        public double getConfidenceThreshold() {
            return confidenceThreshold;
        }

        public void setConfidenceThreshold(double confidenceThreshold) {
            this.confidenceThreshold =
                    confidenceThreshold > 0.0d && confidenceThreshold < 1.0d
                            ? confidenceThreshold
                            : DEFAULT_CONFIDENCE_THRESHOLD;
        }

        public int getTimeoutSeconds() {
            return timeoutSeconds;
        }

        public void setTimeoutSeconds(int timeoutSeconds) {
            this.timeoutSeconds =
                    timeoutSeconds > 0 ? timeoutSeconds : DEFAULT_TIMEOUT_SECONDS;
        }

        public int getMaxHistoryHints() {
            return maxHistoryHints;
        }

        public void setMaxHistoryHints(int maxHistoryHints) {
            this.maxHistoryHints =
                    maxHistoryHints >= 0 ? maxHistoryHints : DEFAULT_MAX_HISTORY_HINTS;
        }
    }

    /** Rejects partial opt-in configuration before any mailbox adapter can start. */
    public void validateEnabledConfiguration() {
        if (!enabled) {
            return;
        }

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
