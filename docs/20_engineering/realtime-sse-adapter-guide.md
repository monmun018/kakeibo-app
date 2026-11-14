# Hướng dẫn mở rộng hạ tầng Realtime SSE qua Adapter

Tài liệu này mô tả cách tích hợp feature mới vào hạ tầng SSE dùng chung (`GET /api/bff/events` → `GET /events`) theo kiến trúc **Thin Signal + REST Read** (#194, #251).

## 1. Hợp đồng Tín hiệu (Envelope & Semantics)

- Mọi tín hiệu đẩy qua SSE dùng `RealtimeSignal`:
  - `type`: tên tín hiệu do feature sở hữu (ví dụ `notification.changed`, `export.completed`).
  - `schemaVersion`: số nguyên dương (hiện tại `1`).
  - `occurredAt`: ISO-8601 UTC timestamp.
  - `resourceId` *(tùy chọn)*: ID tài nguyên liên quan nếu cần invalidate key chi tiết.
  - `eventId` *(tùy chọn)*: ID định danh ổn định để dedup khi cần.
  - `payload` *(tùy chọn)*: giữ rỗng cho Pure Thin Signal; chỉ đính kèm metadata tối thiểu cho UI khi thực sự cần (ví dụ `replayed: true`).
- **Quy tắc con trỏ (`id:` của SSE):** Mặc định **không set** `sseCursorId` cho các luồng best-effort dùng REST recovery. Hiện tại chỉ adapter `receipt` dùng `sseCursorId` để giữ tương thích replay tuần tự trên `receipt_events`.

## 2. Hai lựa chọn tích hợp phía Frontend

1. **Option 1 — Pure Thin Signal -> Coalesced Query Invalidation (Khuyến nghị mặc định):**
   - Khai báo `getInvalidateQueryKeys(signal)` và `getRecoveryQueryKeys(reason)`.
   - Hạ tầng `RealtimeQueryInvalidator` tự động gom tín hiệu theo query key trong cửa sổ cấu hình, khóa **single-flight** và đánh dấu `dirty` nếu có tín hiệu đến trong lúc `GET` đang bay.
2. **Option 2 — Thin Signal + UI/Cache Reaction:**
   - Dùng chung cùng một envelope `RealtimeSignal` và bổ sung `onSignal(signal, ctx)` để patch nhẹ cache đang mở hoặc phát toast UI (cần tôn trọng `payload.replayed !== true` để không lặp toast lịch sử).

## 3. Ví dụ tích hợp một Feature mới

### Backend (`contexts/<feature>/application`)

```java
@Component
public class ExportRealtimeAdapter {
    private final RealtimeSignalPublisher signalPublisher;

    public ExportRealtimeAdapter(RealtimeSignalPublisher signalPublisher) {
        this.signalPublisher = signalPublisher;
    }

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT, fallbackExecution = true)
    public void onExportCompleted(ExportJobCompletedEvent event) {
        signalPublisher.publish(
                event.userId(),
                RealtimeSignal.thin(
                        "export.completed",
                        event.jobId().toString(),
                        event.eventId().toString(),
                        event.occurredAt()));
    }
}
```

- Core (`kakeibo.platform.realtime.RealtimeStreamHub`) **không cần chỉnh sửa**.
- Nếu phát trực tiếp trong service `@Transactional`, dùng `signalPublisher.publishAfterCommit(...)`; rollback transaction sẽ tự động hủy phát tín hiệu.

### Frontend (`features/<feature>/realtime-adapter.ts`)

```ts
import type { RealtimeFeatureAdapter } from "../realtime";
import { exportKeys } from "./queries";

export const exportRealtimeAdapter: RealtimeFeatureAdapter = {
  id: "export",
  eventTypes: ["export.completed"],
  supportedSchemaVersions: [1],
  getInvalidateQueryKeys: (signal) => [
    exportKeys.list(),
    ...(signal.resourceId ? [exportKeys.detail(signal.resourceId)] : []),
  ],
  getRecoveryQueryKeys: () => [exportKeys.list()],
};
```

Đăng ký `exportRealtimeAdapter` vào `DEFAULT_ADAPTERS` trong `frontend/src/providers/RealtimeProvider.tsx`.

## 4. Kế hoạch chuyển tiếp từ `/receipts/events` cũ

1. Toàn bộ màn hình đã đăng nhập chạy dưới `<RealtimeProvider key={session.userId}>` tại `(protected)/layout.tsx`, chỉ mở **1** `EventSource` tới `/api/bff/events` -> `GET /events`.
2. Fallback tạo `EventSource` thứ hai ở `ReceiptInboxScreen`, `ReceiptDetailScreen` và `RootLayout` đã được loại bỏ.
3. Endpoint backend `GET /receipts/events` (`ReceiptEventStreamController`) và BFF `/api/bff/receipt-events` được giữ tạm như compatibility alias dùng chung `RealtimeStreamHub` và `proxySseStream` trong thời gian rollout, và sẽ được gỡ bỏ ở PR dọn dẹp tiếp theo sau khi xác nhận không còn client cũ kết nối.
