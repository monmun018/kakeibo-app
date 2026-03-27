package com.example.kakeibo.contexts.receipt.infrastructure.ocr;

import java.util.ArrayList;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "receipt.ocr")
public class ReceiptOcrProperties {

    private int maxFilesPerReceipt = 5;
    private long maxFileSizeBytes = 10_485_760L;
    private List<String> allowedContentTypes = new ArrayList<>(List.of("image/jpeg", "image/png", "application/pdf"));
    private String storageRoot = "/tmp/kakeibo-receipts";
    private int maxParseRetries = 2;
    private int retentionDays = 90;
    private String cleanupCron = "0 30 2 * * *";
    private int processingTimeoutMinutes = 10;
    private String modelName = "local-heuristic-parser";
    private String promptVersion = "v1";
    private String llmProvider = "heuristic";
    private int llmMaxInputChars = 8000;
    private String geminiApiKey = "";
    private String geminiEndpoint = "https://generativelanguage.googleapis.com/v1beta/models";
    private int geminiTimeoutSeconds = 45;
    private String imageAdapter = "noop";
    private String imageAdapterUrl = "http://receipt-ocr:8000/ocr/image";
    private int imageAdapterTimeoutSeconds = 30;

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
}
