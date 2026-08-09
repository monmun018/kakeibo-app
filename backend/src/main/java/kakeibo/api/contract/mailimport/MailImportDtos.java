package kakeibo.api.contract.mailimport;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** HTTP contracts for the deliberately small Mail Import API boundary. */
public final class MailImportDtos {
  private MailImportDtos() {}

  public record CreateRunRequest(@NotBlank String range) {}

  public record CreateRunResponse(UUID runId, boolean reused) {}

  public record RunResponse(
      UUID id,
      String range,
      String status,
      int attemptCount,
      OffsetDateTime createdAt,
      OffsetDateTime updatedAt) {}

  public record RunHistoryResponse(List<RunResponse> items, int page, int size) {}

  public record ConnectionResponse(UUID connectionId, String forwardingAddress, String status) {}

  public record VerificationCheckResponse(UUID sessionId, String status, boolean ready) {}

  public record RedirectPathResponse(@NotBlank String redirectPath) {}

  public record CandidateActionRequest(@NotNull Long expectedVersion) {}

  public record CandidateReviewRequest(
      @NotNull Long expectedVersion,
      @NotNull BigDecimal amount,
      @NotNull LocalDate transactionDate,
      @NotBlank String merchant,
      UUID accountId,
      UUID categoryId,
      String note) {}

  public record CandidateResponse(
      UUID id,
      String status,
      long version,
      BigDecimal amount,
      LocalDate transactionDate,
      String merchant,
      UUID accountId,
      UUID categoryId,
      String note) {}

  public record CandidatePageResponse(
      List<CandidateResponse> items, String nextCursor, long total) {}

  public record CandidateActionResponse(UUID candidateId, String status, long version) {}

  public record BulkCandidateAction(@NotNull UUID candidateId, @NotNull Long expectedVersion) {}

  public record BulkCandidateRequest(
      @NotNull @Size(min = 1, max = 50) List<BulkCandidateAction> actions) {}

  public record BulkCandidateResponse(List<BulkCandidateOutcomeResponse> outcomes) {}

  public record BulkCandidateOutcomeResponse(UUID candidateId, String status, Long version) {}
}
