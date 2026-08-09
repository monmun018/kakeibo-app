package kakeibo.contexts.imports.mail.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.application.port.MailImportCandidateReviewStore;
import kakeibo.contexts.imports.mail.application.port.MailImportRunReadStore;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import org.springframework.stereotype.Service;

/** Provides user-scoped read projections for the Mail Import HTTP boundary. */
@Service
public class MailImportQueryService {
  private final MailImportCandidateReviewStore candidates;
  private final MailImportRunReadStore runs;

  public MailImportQueryService(
      MailImportCandidateReviewStore candidates, MailImportRunReadStore runs) {
    this.candidates = candidates;
    this.runs = runs;
  }

  public Optional<CandidateView> findCandidate(UUID userId, UUID candidateId) {
    return candidates.findByUserId(userId, candidateId);
  }

  public CandidatePage findCandidates(
      UUID userId, CandidateStatus status, CandidateCursor cursor, int limit, CandidateSort sort) {
    return candidates.findPage(userId, status, cursor, limit, sort);
  }

  public Optional<MailImportRunReadStore.RunView> findRun(UUID userId, UUID runId) {
    return runs.findByUserId(userId, runId);
  }

  public List<MailImportRunReadStore.RunView> findRuns(UUID userId, int page, int size) {
    return runs.findByUserId(userId, page, size);
  }
}
