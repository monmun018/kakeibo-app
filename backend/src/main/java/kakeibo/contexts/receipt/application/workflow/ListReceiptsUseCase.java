package kakeibo.contexts.receipt.application.workflow;

import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ListReceiptsQuery;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ListReceiptsResult;
import kakeibo.contexts.receipt.application.ReceiptOcrApplicationService.ReceiptListItemResult;
import kakeibo.contexts.receipt.domain.model.ReceiptSession;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/** Provides stable cursor pagination over a user's receipt history. */
@Component
@RequiredArgsConstructor
public class ListReceiptsUseCase {

  private static final int DEFAULT_LIMIT = 20;
  private static final int MAX_LIMIT = 100;

  private final ReceiptOcrUseCaseSupport support;

  /**
   * Clamps the requested page size and uses an opaque chronology cursor; one extra row determines
   * whether a next cursor is returned.
   */
  @Transactional(readOnly = true)
  public ListReceiptsResult handle(ListReceiptsQuery query) {
    int limit =
        query.limit() == null ? DEFAULT_LIMIT : Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
    ReceiptOcrUseCaseSupport.Cursor cursor = support.decodeCursor(query.cursor());
    List<ReceiptSession> rows =
        support
            .receiptSessions()
            .findPage(
                query.userId(),
                query.status(),
                cursor != null ? cursor.createdAt() : null,
                cursor != null ? cursor.id() : null,
                limit + 1);
    String nextCursor = null;
    if (rows.size() > limit) {
      ReceiptSession tail = rows.get(limit - 1);
      nextCursor = support.encodeCursor(tail.getCreatedAt(), tail.getId());
      rows = rows.subList(0, limit);
    }
    OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
    List<ReceiptListItemResult> items =
        rows.stream().map(session -> support.toListItem(session, now)).toList();
    return new ListReceiptsResult(items, nextCursor);
  }
}
