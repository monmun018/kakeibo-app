package kakeibo.contexts.imports.mail.application;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;
import org.springframework.stereotype.Service;

/** Provides user-scoped read projections for the Mail Import HTTP boundary. */
@Service
public class MailImportQueryService {
    private final MailCandidateQueryRepository candidates;
    private final MailRunQueryRepository runs;

    /** Creates the HTTP-facing read service over independent candidate and run projections. */
    public MailImportQueryService(
            MailCandidateQueryRepository candidates, MailRunQueryRepository runs) {
        this.candidates = candidates;
        this.runs = runs;
    }

    /** Returns one user-owned candidate projection. */
    public Optional<CandidateView> findCandidate(UUID userId, UUID candidateId) {
        return candidates.findByUserId(userId, candidateId);
    }

    /** Returns one user-owned cursor page for the requested lifecycle state. */
    public CandidatePage findCandidates(
            UUID userId, CandidateStatus status, CandidateCursor cursor, int limit, CandidateSort sort) {
        return candidates.findPage(userId, status, cursor, limit, sort);
    }

    /** Returns one user-owned run projection. */
    public Optional<MailRunQueryRepository.RunView> findRun(UUID userId, UUID runId) {
        return runs.findByUserId(userId, runId);
    }

    /** Returns one page of user-owned run history. */
    public List<MailRunQueryRepository.RunView> findRuns(UUID userId, int page, int size) {
        return runs.findByUserId(userId, page, size);
    }
}
