package kakeibo.contexts.imports.mail.application;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.imports.mail.application.port.CandidateCursor;
import kakeibo.contexts.imports.mail.application.port.CandidatePage;
import kakeibo.contexts.imports.mail.application.port.CandidateSort;
import kakeibo.contexts.imports.mail.application.port.CandidateView;
import kakeibo.contexts.imports.mail.domain.candidate.CandidateStatus;

/** Reads user-scoped candidate projections independently of locked review mutations. */
public interface MailCandidateQueryRepository {

    /** Returns a candidate projection only when it belongs to the supplied user. */
    Optional<CandidateView> findByUserId(UUID userId, UUID candidateId);

    /** Returns one stable cursor page within a user and candidate status. */
    CandidatePage findPage(
            UUID userId, CandidateStatus status, CandidateCursor cursor, int limit, CandidateSort sort);
}
