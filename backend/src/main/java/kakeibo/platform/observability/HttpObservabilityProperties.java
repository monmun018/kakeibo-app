package kakeibo.platform.observability;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/** Configuration properties controlling HTTP completion logging and slow-request thresholds. */
@Component
@ConfigurationProperties(prefix = "app.observability.http")
public class HttpObservabilityProperties {

    private boolean completionLogEnabled = true;
    private boolean includeResourceSnapshot = true;
    private long slowRequestThresholdMs = 1500L;
    private List<String> skipPathPrefixes = new ArrayList<>(List.of("/health", "/actuator/health"));

    public boolean isCompletionLogEnabled() {
        return completionLogEnabled;
    }

    public void setCompletionLogEnabled(boolean completionLogEnabled) {
        this.completionLogEnabled = completionLogEnabled;
    }

    public boolean isIncludeResourceSnapshot() {
        return includeResourceSnapshot;
    }

    public void setIncludeResourceSnapshot(boolean includeResourceSnapshot) {
        this.includeResourceSnapshot = includeResourceSnapshot;
    }

    public long getSlowRequestThresholdMs() {
        return slowRequestThresholdMs;
    }

    public void setSlowRequestThresholdMs(long slowRequestThresholdMs) {
        this.slowRequestThresholdMs = slowRequestThresholdMs;
    }

    public List<String> getSkipPathPrefixes() {
        return skipPathPrefixes;
    }

    public void setSkipPathPrefixes(List<String> skipPathPrefixes) {
        this.skipPathPrefixes = skipPathPrefixes;
    }
}
