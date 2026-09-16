package kakeibo.contexts.imports.mail.application.port;

import java.util.List;

/** One cursor page of candidate review projections. */
public record CandidatePage(List<CandidateView> items, CandidateCursor nextCursor, long total) {}
