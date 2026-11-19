package kakeibo.contexts.receipt.infrastructure.ocr;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "receipt.ocr")
public class ReceiptOcrProperties {

    private int maxFilesPerReceipt = 5;
    private long maxFileSizeBytes = 10 * 1024 * 1024L;
    private List<String> allowedContentTypes =
            new ArrayList<>(List.of("image/jpeg", "image/png", "image/webp", "image/heic", "application/pdf"));
    private String storageRoot = "/tmp/kakeibo-receipts";
    private int maxParseRetries = 2;
    private int retentionDays = 90;
    private String cleanupCron = "0 30 2 * * *";
    private int processingTimeoutMinutes = 10;
    private int awaitingUploadTtlMinutes = 30;
    private int queuedTimeoutMinutes = 5;
    private int heartbeatIntervalSeconds = 30;
    private int previewUrlTtlMinutes = 5;
    private String exchange = "kakeibo.receipt.ocr";
    private String queue = "kakeibo.receipt.ocr.jobs";
    private String deadLetterExchange = "kakeibo.receipt.ocr.dlx";
    private String deadLetterQueue = "kakeibo.receipt.ocr.jobs.dlq";
    private String routingKey = "receipt.ocr.process";
    private long outboxPollMs = 2000L;
    private int outboxMaxRetries = 25;
    private String modelName = "gemini-3.5-flash-lite";
    private String promptVersion = "v1";
    private String llmProvider = "heuristic";
    private int llmMaxInputChars = 8000;
    private String geminiApiKey = "";
    private String geminiEndpoint = "https://generativelanguage.googleapis.com/v1beta/models";
    private int geminiTimeoutSeconds = 45;
    private String imageAdapter = "noop";
    private String imageAdapterUrl = "";
    private int imageAdapterTimeoutSeconds = 30;
    private String lambdaS3Bucket = "";
    private String lambdaS3Region = "";
    private String lambdaS3Prefix = "receipt-ocr/lambda-staging";
    private String processingMode = "legacy";
    private String profile = "jp-receipt-v1";
    private String localProcessUrl = "";
    private int localProcessTimeoutSeconds = 45;

    public int getMaxFilesPerReceipt() {
        return maxFilesPerReceipt;
    }

    public void setMaxFilesPerReceipt(int maxFilesPerReceipt) {
        this.maxFilesPerReceipt = maxFilesPerReceipt;
    }

    public long getMaxFileSizeBytes() {
        return maxFileSizeBytes;
    }

    public void setMaxFileSizeBytes(long maxFileSizeBytes) {
        this.maxFileSizeBytes = maxFileSizeBytes;
    }

    public List<String> getAllowedContentTypes() {
        return allowedContentTypes;
    }

    public void setAllowedContentTypes(List<String> allowedContentTypes) {
        this.allowedContentTypes = allowedContentTypes;
    }

    public String getStorageRoot() {
        return storageRoot;
    }

    public void setStorageRoot(String storageRoot) {
        this.storageRoot = storageRoot;
    }

    public int getMaxParseRetries() {
        return maxParseRetries;
    }

    public void setMaxParseRetries(int maxParseRetries) {
        this.maxParseRetries = maxParseRetries;
    }

    public int getRetentionDays() {
        return retentionDays;
    }

    public void setRetentionDays(int retentionDays) {
        this.retentionDays = retentionDays;
    }

    public String getCleanupCron() {
        return cleanupCron;
    }

    public void setCleanupCron(String cleanupCron) {
        this.cleanupCron = cleanupCron;
    }

    public int getProcessingTimeoutMinutes() {
        return processingTimeoutMinutes;
    }

    public void setProcessingTimeoutMinutes(int processingTimeoutMinutes) {
        this.processingTimeoutMinutes = processingTimeoutMinutes;
    }

    public int getAwaitingUploadTtlMinutes() {
        return awaitingUploadTtlMinutes;
    }

    public void setAwaitingUploadTtlMinutes(int awaitingUploadTtlMinutes) {
        this.awaitingUploadTtlMinutes = awaitingUploadTtlMinutes;
    }

    public int getQueuedTimeoutMinutes() {
        return queuedTimeoutMinutes;
    }

    public void setQueuedTimeoutMinutes(int queuedTimeoutMinutes) {
        this.queuedTimeoutMinutes = queuedTimeoutMinutes;
    }

    public int getHeartbeatIntervalSeconds() {
        return heartbeatIntervalSeconds;
    }

    public void setHeartbeatIntervalSeconds(int heartbeatIntervalSeconds) {
        this.heartbeatIntervalSeconds = heartbeatIntervalSeconds;
    }

    public int getPreviewUrlTtlMinutes() {
        return previewUrlTtlMinutes;
    }

    public void setPreviewUrlTtlMinutes(int previewUrlTtlMinutes) {
        this.previewUrlTtlMinutes = previewUrlTtlMinutes;
    }

    public String getExchange() {
        return exchange;
    }

    public void setExchange(String exchange) {
        this.exchange = exchange;
    }

    public String getQueue() {
        return queue;
    }

    public void setQueue(String queue) {
        this.queue = queue;
    }

    public String getDeadLetterExchange() {
        return deadLetterExchange;
    }

    public void setDeadLetterExchange(String deadLetterExchange) {
        this.deadLetterExchange = deadLetterExchange;
    }

    public String getDeadLetterQueue() {
        return deadLetterQueue;
    }

    public void setDeadLetterQueue(String deadLetterQueue) {
        this.deadLetterQueue = deadLetterQueue;
    }

    public String getRoutingKey() {
        return routingKey;
    }

    public void setRoutingKey(String routingKey) {
        this.routingKey = routingKey;
    }

    public long getOutboxPollMs() {
        return outboxPollMs;
    }

    public void setOutboxPollMs(long outboxPollMs) {
        this.outboxPollMs = outboxPollMs;
    }

    public int getOutboxMaxRetries() {
        return outboxMaxRetries;
    }

    public void setOutboxMaxRetries(int outboxMaxRetries) {
        this.outboxMaxRetries = outboxMaxRetries;
    }

    public String getModelName() {
        return modelName;
    }

    public void setModelName(String modelName) {
        this.modelName = modelName;
    }

    public String getPromptVersion() {
        return promptVersion;
    }

    public void setPromptVersion(String promptVersion) {
        this.promptVersion = promptVersion;
    }

    public String getLlmProvider() {
        return llmProvider;
    }

    public void setLlmProvider(String llmProvider) {
        this.llmProvider = llmProvider;
    }

    public int getLlmMaxInputChars() {
        return llmMaxInputChars;
    }

    public void setLlmMaxInputChars(int llmMaxInputChars) {
        this.llmMaxInputChars = llmMaxInputChars;
    }

    public String getGeminiApiKey() {
        return geminiApiKey;
    }

    public void setGeminiApiKey(String geminiApiKey) {
        this.geminiApiKey = geminiApiKey;
    }

    public String getGeminiEndpoint() {
        return geminiEndpoint;
    }

    public void setGeminiEndpoint(String geminiEndpoint) {
        this.geminiEndpoint = geminiEndpoint;
    }

    public int getGeminiTimeoutSeconds() {
        return geminiTimeoutSeconds;
    }

    public void setGeminiTimeoutSeconds(int geminiTimeoutSeconds) {
        this.geminiTimeoutSeconds = geminiTimeoutSeconds;
    }

    public String getImageAdapter() {
        return imageAdapter;
    }

    public void setImageAdapter(String imageAdapter) {
        this.imageAdapter = imageAdapter;
    }

    public String getImageAdapterUrl() {
        return imageAdapterUrl;
    }

    public void setImageAdapterUrl(String imageAdapterUrl) {
        this.imageAdapterUrl = imageAdapterUrl;
    }

    public int getImageAdapterTimeoutSeconds() {
        return imageAdapterTimeoutSeconds;
    }

    public void setImageAdapterTimeoutSeconds(int imageAdapterTimeoutSeconds) {
        this.imageAdapterTimeoutSeconds = imageAdapterTimeoutSeconds;
    }

    public String getLambdaS3Bucket() {
        return lambdaS3Bucket;
    }

    public void setLambdaS3Bucket(String lambdaS3Bucket) {
        this.lambdaS3Bucket = lambdaS3Bucket;
    }

    public String getLambdaS3Region() {
        return lambdaS3Region;
    }

    public void setLambdaS3Region(String lambdaS3Region) {
        this.lambdaS3Region = lambdaS3Region;
    }

    public String getLambdaS3Prefix() {
        return lambdaS3Prefix;
    }

    public void setLambdaS3Prefix(String lambdaS3Prefix) {
        this.lambdaS3Prefix = lambdaS3Prefix;
    }

    public String getProcessingMode() {
        return processingMode;
    }

    public void setProcessingMode(String processingMode) {
        this.processingMode = processingMode;
    }

    public String getProfile() {
        return profile;
    }

    public void setProfile(String profile) {
        this.profile = profile;
    }

    public String getLocalProcessUrl() {
        return localProcessUrl;
    }

    public void setLocalProcessUrl(String localProcessUrl) {
        this.localProcessUrl = localProcessUrl;
    }

    public int getLocalProcessTimeoutSeconds() {
        return localProcessTimeoutSeconds;
    }

    public void setLocalProcessTimeoutSeconds(int localProcessTimeoutSeconds) {
        this.localProcessTimeoutSeconds = localProcessTimeoutSeconds;
    }
}
