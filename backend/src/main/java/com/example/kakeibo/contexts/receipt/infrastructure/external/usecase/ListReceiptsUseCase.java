package com.example.kakeibo.contexts.receipt.infrastructure.external.usecase;

import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ListReceiptsQuery;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ListReceiptsResult;
import com.example.kakeibo.contexts.receipt.infrastructure.external.ReceiptOcrApplicationService.ReceiptListItemResult;
import com.example.kakeibo.contexts.receipt.infrastructure.persistence.ReceiptSessionEntity;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

@Component
@RequiredArgsConstructor
public class ListReceiptsUseCase {

    private static final int DEFAULT_LIMIT = 20;
    private static final int MAX_LIMIT = 100;

    private final ReceiptOcrUseCaseSupport support;

    @Transactional(readOnly = true)
    public ListReceiptsResult handle(ListReceiptsQuery query) {
        int limit = query.limit() == null ? DEFAULT_LIMIT : Math.min(Math.max(query.limit(), 1), MAX_LIMIT);
        ReceiptOcrUseCaseSupport.Cursor cursor = support.decodeCursor(query.cursor());
        List<ReceiptSessionEntity> rows = support.receiptSessionRepository().findListPage(
                query.userId(),
                query.status(),
                cursor != null ? cursor.createdAt() : null,
                cursor != null ? cursor.id() : null,
                limit + 1);
        String nextCursor = null;
        if (rows.size() > limit) {
            ReceiptSessionEntity tail = rows.get(limit - 1);
            nextCursor = support.encodeCursor(tail.getCreatedAt(), tail.getId());
            rows = rows.subList(0, limit);
        }
        OffsetDateTime now = OffsetDateTime.now(ZoneOffset.UTC);
        List<ReceiptListItemResult> items = rows.stream()
                .map(session -> support.toListItem(session, now))
                .toList();
        return new ListReceiptsResult(items, nextCursor);
    }
}
