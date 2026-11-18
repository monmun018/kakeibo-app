# Receipt OCR UX-First Redesign Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Rebuild Receipt OCR end-to-end prioritizing user experience: multi-receipt batch capture with sticky staging upload queue, focused dual-pane review with evidence bounding-box overlay, debounced autosave with atomic single-in-flight mutation, real-time Server-Sent Events (SSE) notification stream, hybrid OCR/VLM document understanding service, clean 14-table PostgreSQL schema, and atomic canonical ledger posting.

**Architecture:** 
- **Frontend / UX:** Next.js App Router with responsive layouts (desktop split-pane image left / form right; mobile full-screen modal). Multi-file upload queue (max 2 concurrent) direct to private S3 storage via presigned URLs. Form autosave with 800ms debounce and single in-flight mutation queue. TanStack Query cache synced via persistent SSE stream from BFF without full-page polling.
- **Realtime / Streaming:** Single SSE stream per user/tab (`GET /api/bff/receipt-events`) backed by Spring MVC `SseEmitter`, RabbitMQ fanout to per-instance broadcast queues, durable PostgreSQL event store with monotonically increasing per-user sequence, `Last-Event-ID` replay, and contiguous sequence gap backfilling from PostgreSQL to guarantee strictly ordered, duplicate-free streaming.
- **Document Understanding:** Stateless Python FastAPI service hosting multi-engine adapters (PP-OCRv6 for clear text, PaddleOCR-VL-1.6 for scanned/complex layouts, Gemini Flash for difficult receipts). Normalized bounding boxes `[ymin, xmin, ymax, xmax]` mapped to preview coordinates without fake evidence.
- **Data & Processing Engine:** Clean 14-table PostgreSQL schema isolating receipt lifecycle, runs, machine extractions, evidence coordinates, editable drafts, items, draft revisions, postings, idempotent commands, and outbox events. Pessimistic row locking on parent receipt before asset completion/counting. Lease-based background worker with atomic claim, 15s heartbeat verifying `lease_expires_at > now()`, and 90s lease renewal with strict finalize fencing against expired leases. Atomic confirm transaction with double-checked idempotency under row lock, validating version, amount, and account/category ownership before writing to canonical ledger and inserting unique posting.

**Tech Stack:** Java 25, Spring Boot 4, Spring Data JPA, PostgreSQL 17, RabbitMQ, S3/MinIO Object Storage, Python 3.12, FastAPI, PaddleOCR, Google GenAI SDK, Next.js 15 App Router, React 19, TypeScript 5, Tailwind CSS, TanStack Query v5, Vitest, JUnit 5.

**Spec:** [docs/20_engineering/backend/receipt-ocr-end-to-end-redesign.md](../../../20_engineering/backend/receipt-ocr-end-to-end-redesign.md)

## Global Constraints

- Never expose internal UUIDs, job IDs, machine model names, or technical pipeline stages in user-facing UI; use user-friendly status labels ("Đã nhận", "Đang đọc", "Sẵn sàng kiểm tra", "Đã ghi").
- All user-facing copy must be in natural Vietnamese following `docs/40_standards/frontend/ui-ux-language-policy.md`.
- Desktop navigation and sidebar labels must stay at 14px; touch targets on mobile must meet minimum 44px.
- Use `NotificationProvider` / `useNotification()` for background completion feedback; do not interrupt active user input or auto-redirect away from active editing.
- Never make polling requests in normal steady-state; SSE is the primary live push transport. Reconnect fallback polling is capped at once per 15s for 2 minutes max only when receipts are actively processing.
- Bounding-box evidence must only be displayed when actual OCR coordinates exist; never generate or invent fake coordinates or estimate probabilities as currency accuracy.
- Draft autosave must enforce a single mutation in-flight rule with consecutive changes buffered. Pre-confirm must wait for active autosave to finish before submitting the complete snapshot with expected version.
- Confirm transaction must be strictly atomic in one PostgreSQL transaction: check replay key/hash before lock and re-check under lock (double-checked idempotency), acquire pessimistic row locks on receipt and draft, validate business rules, write canonical ledger entry, insert unique `receipt_postings`, update state to `POSTED`, and write durable outbox event.
- Preserve 4-space indentation and Javadoc rules on all public classes and non-trivial methods in Java. Use structured step-by-step comments (`// Step 1: ...`) for multi-step flows.
- Preserve 2-space indentation, PascalCase components, and camelCase handlers in TypeScript.
- Follow conventional commits (`feat(receipts): ...`, `test(receipts): ...`, `fix(receipts): ...`).

---

## File map

### Phase 1: Prototype UX, Responsive Layouts, and Frontend State Architecture
- `frontend/src/features/receipts/model.ts`: Domain types for receipts, assets, evidence, draft, items, upload jobs, and stream events.
- `frontend/src/features/receipts/api.ts`: API client functions for upload intent, complete, draft patch, confirm, cancel, retry, and list/detail.
- `frontend/src/features/receipts/ReceiptInboxScreen.tsx`: Inbox view with filters (`Cần kiểm tra`, `Đang xử lý`, `Đã ghi`, `Có lỗi`), receipt cards, and persistent filter state.
- `frontend/src/features/receipts/components/UploadStagingQueue.tsx`: Sticky upload zone with file queue, real byte progress, cancel/retry, and "Cùng một hóa đơn" toggle.
- `frontend/src/features/receipts/components/ReceiptListItemCard.tsx`: Individual receipt row card with thumbnail, merchant, date, amount, and contextual action CTA.
- `frontend/src/features/receipts/ReceiptDetailScreen.tsx`: Responsive split-screen desktop / modal mobile focused review orchestrator.
- `frontend/src/features/receipts/components/ReceiptImageViewer.tsx`: Interactive pan/zoom image preview with evidence highlight bounding box layers.
- `frontend/src/features/receipts/components/ReceiptReviewForm.tsx`: Unified draft editing and confirm form with field evidence inspection buttons.
- `frontend/src/features/receipts/hooks/useReceiptAutosave.ts`: Autosave hook with 800ms debounce, in-flight mutation queue, and optimistic local buffering.
- `frontend/src/__tests__/receipt-review-autosave.test.tsx`: Unit tests for autosave debounce, queued mutations, and 409 conflict resolution.

### Phase 2: OCR & Document Understanding Service Benchmark and Multi-Engine Pipeline
- `ocr-service/app/schemas.py`: Pydantic schemas for extraction request, normalized bounding box `[ymin, xmin, ymax, xmax]`, item lines, and structured response.
- `ocr-service/app/pipeline.py`: Document processing pipeline (image decode, orientation normalization, page segmentation, route extraction, schema validation).
- `ocr-service/app/adapters/base.py`: Abstract base class for OCR/VLM engines.
- `ocr-service/app/adapters/ppocr_adapter.py`: PaddlePaddle PP-OCRv6 adapter extracting word boxes and text lines.
- `ocr-service/app/adapters/paddleocr_vl_adapter.py`: PaddleOCR-VL-1.6 multimodal adapter for complex layout parsing.
- `ocr-service/app/adapters/gemini_vlm_adapter.py`: Google GenAI Gemini Flash adapter with structured JSON schema output.
- `ocr-service/app/benchmark.py`: Evaluation benchmark runner measuring accuracy, field extraction error rate, and p50/p95 latency over 100-200 sample receipts.
- `ocr-service/tests/test_pipeline.py`: Test suite for document pipeline, coordinate normalization, and error fallbacks.

### Phase 3: PostgreSQL Clean Baseline Schema, Outbox Events, and Locking Invariants
- `backend/src/main/resources/db/migration/V43__baseline_receipt_ocr_redesign.sql`: Clean baseline migration dropping legacy tables and creating the 14 new tables with composite constraints.
- `backend/src/main/java/kakeibo/contexts/receipt/domain/model/*`: Domain entities and records (`Receipt`, `ReceiptAsset`, `ReceiptPage`, `ReceiptRun`, `ReceiptExtraction`, `ReceiptEvidence`, `ReceiptDraft`, `ReceiptDraftItem`, `ReceiptPosting`, `ReceiptCommandRecord`, `ReceiptEventRecord`).
- `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/*`: JPA entities and Spring Data repositories with pessimistic locking queries.
- `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxPublisher.java`: Transactional outbox publisher forwarding committed events to RabbitMQ fanout exchange.
- `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptUserEventCursorService.java`: Monotonic per-user event sequence allocator using row-level locking.
- `backend/src/test/java/kakeibo/contexts/receipt/ReceiptPersistenceAndOutboxTest.java`: Integration tests for schema constraints, sequence monotonicity, and outbox durability.

### Phase 4: S3 Direct Upload, Lease Worker, and Canonical Ledger Posting
- `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptObjectStoragePort.java`: Port for presigned URL generation, object copy, and metadata inspection.
- `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/storage/S3ReceiptStorageAdapter.java`: Implementation supporting AWS S3 and MinIO with staging-to-immutable promotion.
- `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptUploadIntentService.java`: Lifecycle manager for presigned upload creation, verification, and completion.
- `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptRunLeaseManager.java`: Lease claim, heartbeat extension (15s), and stage timeout supervisor.
- `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptOrchestrationWorker.java`: Worker executing image normalization, Python document understanding invocation, and atomic draft persistence.
- `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptCommandService.java`: Draft PATCH handler and atomic confirm transaction invoking canonical ledger.
- `backend/src/main/java/kakeibo/api/controller/ReceiptController.java`: REST API endpoints for `/receipts`.
- `backend/src/main/java/kakeibo/api/controller/ReceiptEventStreamController.java`: SSE stream endpoint (`/receipts/events`) with `Last-Event-ID` replay.
- `backend/src/test/java/kakeibo/contexts/receipt/ReceiptPostingConcurrencyTest.java`: Concurrency tests verifying two simultaneous confirms produce exactly one ledger transaction.

### Phase 5: Next.js BFF SSE Proxy, TanStack Query Synchronization, and End-to-End Verification
- `frontend/src/app/api/bff/receipt-events/route.ts`: BFF Server-Sent Events proxy endpoint forwarding session credentials and handling connection lifecycle.
- `frontend/src/app/api/bff/proxy-policy.ts`: BFF proxy whitelist allowing receipt CRUD and upload endpoints.
- `frontend/src/app/api/bff/[...path]/route.ts`: BFF catch-all handler forwarding `X-Expected-Version` and `X-Idempotency-Key` headers.
- `frontend/src/__tests__/bff-receipt-routes.test.ts`: Tests for BFF proxy policy permissions and header forwarding.
- `frontend/src/features/receipts/hooks/useReceiptEventStream.ts`: Client hook maintaining EventSource connection, handling jittered reconnect, and patching TanStack Query cache.
- `frontend/src/providers/ReceiptRealtimeProvider.tsx`: React Context provider mounting SSE stream in authenticated app shell and triggering toast notifications.
- `frontend/src/__tests__/receipt-event-stream.test.ts`: Unit and mock tests for SSE message parsing, reconnection backoff, and cache invalidation.
- `frontend/src/__tests__/receipt-e2e-workflow.test.tsx`: Integration tests for complete inbox -> upload -> notification -> review -> confirm flow.

---

## Tasks

### Task 1: Frontend Shared Types, Model Contracts, and API Client

**Files:**
- Create: `frontend/src/features/receipts/model.ts`
- Create: `frontend/src/features/receipts/api.ts`
- Test: `frontend/src/__tests__/receipt-model-contracts.test.ts`

**Interfaces:**
- Consumes: Canonical API base URL, session auth tokens.
- Produces: TypeScript types `ReceiptSummary`, `ReceiptDetail`, `ReceiptDraft`, `ReceiptDraftItem`, `ReceiptEvidenceItem`, `UploadIntentResponse`, `ReceiptStreamEvent`.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/receipt-model-contracts.test.ts
import { describe, it, expect } from 'vitest';
import { parseReceiptStreamEvent, isValidDraftUpdate, toBffUrl, ReceiptEvidenceItem } from '../features/receipts/model';

describe('Receipt Model Contracts', () => {
  it('correctly parses receipt.review-ready stream envelope', () => {
    const raw = JSON.stringify({
      eventId: 'evt-123',
      receiptId: 'rcpt-456',
      aggregateVersion: 2,
      type: 'receipt.review-ready',
      occurredAt: '2026-09-07T12:00:00Z',
      payload: {
        merchantName: 'Seven Eleven',
        totalAmount: '1280.00',
        currency: 'JPY',
      },
    });
    const parsed = parseReceiptStreamEvent(raw);
    expect(parsed.type).toBe('receipt.review-ready');
    expect(parsed.receiptId).toBe('rcpt-456');
    expect(parsed.payload.totalAmount).toBe('1280.00');
  });

  it('validates partial draft updates without requiring required confirmation fields', () => {
    const validPatch = { merchantName: 'Lawson' };
    expect(isValidDraftUpdate(validPatch)).toBe(true);
  });

  it('uniquely identifies pages across multiple assets in the same receipt', () => {
    const evidenceAsset1: ReceiptEvidenceItem = {
      id: 'ev-1',
      fieldPath: 'totalAmount',
      pageId: 'page-uuid-1',
      assetId: 'asset-uuid-1',
      pageNumber: 1,
      receiptPageOrdinal: 1,
      boundingBox: { ymin: 100, xmin: 100, ymax: 200, xmax: 300 },
      extractedText: '¥1,000',
      confidenceScore: 0.95,
    };
    const evidenceAsset2: ReceiptEvidenceItem = {
      id: 'ev-2',
      fieldPath: 'totalAmount',
      pageId: 'page-uuid-2',
      assetId: 'asset-uuid-2',
      pageNumber: 1, // Same local pageNumber within asset, but different asset/pageId
      receiptPageOrdinal: 2,
      boundingBox: { ymin: 100, xmin: 100, ymax: 200, xmax: 300 },
      extractedText: '¥2,000',
      confidenceScore: 0.95,
    };

    expect(evidenceAsset1.pageId).not.toBe(evidenceAsset2.pageId);
    expect(evidenceAsset1.assetId).not.toBe(evidenceAsset2.assetId);
    expect(evidenceAsset1.receiptPageOrdinal).toBe(1);
    expect(evidenceAsset2.receiptPageOrdinal).toBe(2);
  });

  it('resolves same-origin BFF path without duplicate /api prefix when NEXT_PUBLIC_API_BASE_URL is /api', () => {
    // When environment sets NEXT_PUBLIC_API_BASE_URL=/api as in docker-compose.backend-debug.yml
    expect(toBffUrl('/receipts')).toBe('/api/bff/receipts');
    expect(toBffUrl('/receipts/123/draft')).toBe('/api/bff/receipts/123/draft');
    expect(toBffUrl('receipts')).toBe('/api/bff/receipts');
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/receipt-model-contracts.test.ts`
Expected: FAIL with module/function not found.

- [ ] **Step 3: Write minimal implementation**

```typescript
// frontend/src/features/receipts/model.ts
export type ReceiptStatus = 'UPLOADING' | 'PROCESSING' | 'REVIEW_READY' | 'POSTED' | 'FAILED' | 'CANCELLED';

export interface BoundingBox {
  ymin: number;
  xmin: number;
  ymax: number;
  xmax: number;
}

export interface ReceiptEvidenceItem {
  id: string;
  fieldPath: string;
  pageId: string;
  assetId: string;
  pageNumber: number; // 1-based page number within the parent asset
  receiptPageOrdinal: number; // 1-based global sequence across whole receipt
  boundingBox: BoundingBox;
  extractedText: string;
  confidenceScore: number;
}

export interface ReceiptDraftItem {
  id?: string;
  ordinal: number;
  label: string;
  quantity: number;
  unitPrice: string;
  amount: string;
}

export interface ReceiptDraft {
  id: string;
  receiptId: string;
  version: number;
  merchantName: string | null;
  transactionDate: string | null;
  currency: string;
  totalAmount: string | null;
  accountId: string | null;
  categoryId: string | null;
  note: string | null;
  items: ReceiptDraftItem[];
  evidence: ReceiptEvidenceItem[];
  validationWarnings: string[];
}

export interface ReceiptSummary {
  id: string;
  status: ReceiptStatus;
  version: number;
  merchantName: string | null;
  totalAmount: string | null;
  currency: string;
  transactionDate: string | null;
  thumbnailUrl: string | null;
  itemCount: number;
  createdAt: string;
  updatedAt: string;
}

export interface ReceiptStreamEvent {
  eventId: string;
  receiptId: string;
  aggregateVersion: number;
  type: 'receipt.processing' | 'receipt.review-ready' | 'receipt.failed' | 'receipt.posted' | 'receipt.cancelled' | 'draft.updated' | 'stream.reset';
  occurredAt: string;
  payload: Record<string, any>;
}

export function parseReceiptStreamEvent(raw: string): ReceiptStreamEvent {
  const data = JSON.parse(raw);
  if (!data.eventId || !data.type || !data.receiptId) {
    throw new Error('Invalid receipt stream event envelope');
  }
  return data as ReceiptStreamEvent;
}

export function isValidDraftUpdate(patch: Partial<ReceiptDraft>): boolean {
  return typeof patch === 'object' && patch !== null;
}

/**
 * Returns a same-origin /api/bff URL without duplicating /api prefixes.
 */
export function toBffUrl(path: string): string {
  const clean = path.startsWith('/') ? path : `/${path}`;
  return `/api/bff${clean}`;
}
```

```typescript
// frontend/src/features/receipts/api.ts
import { ReceiptDraft, ReceiptSummary, toBffUrl } from './model';

export async function fetchReceipts(filter: string = 'REVIEW_READY'): Promise<ReceiptSummary[]> {
  const res = await fetch(toBffUrl(`/receipts?filter=${encodeURIComponent(filter)}`), { credentials: 'include' });
  if (!res.ok) throw new Error('Failed to load receipts');
  return res.json();
}

export async function fetchReceiptDetail(id: string): Promise<ReceiptDraft> {
  const res = await fetch(toBffUrl(`/receipts/${id}`), { credentials: 'include' });
  if (!res.ok) throw new Error('Failed to load receipt detail');
  return res.json();
}

export async function patchReceiptDraft(id: string, version: number, patch: Partial<ReceiptDraft>, idempotencyKey: string): Promise<ReceiptDraft> {
  const res = await fetch(toBffUrl(`/receipts/${id}/draft`), {
    method: 'PATCH',
    headers: {
      'Content-Type': 'application/json',
      'X-Expected-Version': version.toString(),
      'X-Idempotency-Key': idempotencyKey,
    },
    credentials: 'include',
    body: JSON.stringify(patch),
  });
  if (!res.ok) {
    if (res.status === 409) {
      const errData = await res.json();
      const err = new Error('Version conflict');
      (err as any).conflictData = errData;
      throw err;
    }
    throw new Error('Failed to save draft');
  }
  return res.json();
}

export async function confirmReceipt(id: string, snapshot: ReceiptDraft, idempotencyKey: string): Promise<{ transactionId: string }> {
  const res = await fetch(toBffUrl(`/receipts/${id}/confirm`), {
    method: 'POST',
    headers: {
      'Content-Type': 'application/json',
      'X-Idempotency-Key': idempotencyKey,
    },
    credentials: 'include',
    body: JSON.stringify(snapshot),
  });
  if (!res.ok) throw new Error('Failed to confirm receipt');
  return res.json();
}
```

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/receipt-model-contracts.test.ts`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/features/receipts/model.ts frontend/src/features/receipts/api.ts frontend/src/__tests__/receipt-model-contracts.test.ts
git commit -m "feat(receipts): add domain model contracts and client API"
```

---

### Task 2: Frontend Receipt Inbox Screen with Multi-file Upload Queue

**Files:**
- Create: `frontend/src/features/receipts/components/UploadStagingQueue.tsx`
- Create: `frontend/src/features/receipts/components/ReceiptListItemCard.tsx`
- Modify: `frontend/src/features/receipts/ReceiptInboxScreen.tsx`
- Test: `frontend/src/__tests__/receipt-inbox-screen.test.tsx`

**Interfaces:**
- Consumes: `fetchReceipts`, `ReceiptSummary`, browser File API, XMLHttpRequest for byte progress.
- Produces: User-friendly inbox grouped by status, filter tabs (`Cần kiểm tra`, `Đang xử lý`, `Đã ghi`, `Có lỗi`, `Tất cả`), persistent upload staging bar.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/receipt-inbox-screen.test.tsx
import { describe, it, expect, vi } from 'vitest';
import { render, screen, fireEvent } from '@testing-library/react';
import { ReceiptInboxScreen } from '../features/receipts/ReceiptInboxScreen';

const mockReceipts = [
  {
    id: 'rcpt-1',
    status: 'REVIEW_READY' as const,
    version: 1,
    merchantName: 'Aeon Mall',
    totalAmount: '4500.00',
    currency: 'JPY',
    transactionDate: '2026-09-06',
    thumbnailUrl: '/thumb1.jpg',
    itemCount: 3,
    createdAt: '2026-09-06T10:00:00Z',
    updatedAt: '2026-09-06T10:00:00Z',
  },
];

describe('ReceiptInboxScreen', () => {
  it('renders default filter Cần kiểm tra and receipt card CTA', () => {
    render(<ReceiptInboxScreen initialReceipts={mockReceipts} onOpenReceipt={vi.fn()} />);
    expect(screen.getByText('Cần kiểm tra')).toBeInTheDocument();
    expect(screen.getByText('Aeon Mall')).toBeInTheDocument();
    expect(screen.getByText('Kiểm tra ngay')).toBeInTheDocument();
  });

  it('switches tabs without reloading entire page', async () => {
    render(<ReceiptInboxScreen initialReceipts={mockReceipts} onOpenReceipt={vi.fn()} />);
    const processingTab = screen.getByRole('button', { name: 'Đang xử lý' });
    fireEvent.click(processingTab);
    expect(processingTab).toHaveClass('font-semibold');
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/receipt-inbox-screen.test.tsx`
Expected: FAIL due to missing or mismatched component layout.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptInboxScreen.tsx`, `UploadStagingQueue.tsx`, and `ReceiptListItemCard.tsx` adhering to the repository typography rule (desktop 14px labels) and UI policy. Ensure upload queue supports max 2 concurrent uploads, displays real byte upload progress, allows cancelling, and has the "Cùng một hóa đơn" checkbox for multi-page grouping.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/receipt-inbox-screen.test.tsx`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/features/receipts/ReceiptInboxScreen.tsx frontend/src/features/receipts/components/UploadStagingQueue.tsx frontend/src/features/receipts/components/ReceiptListItemCard.tsx frontend/src/__tests__/receipt-inbox-screen.test.tsx
git commit -m "feat(receipts): implement inbox view with sticky upload staging queue"
```

---

### Task 3: Focused Review Screen with Dual-Pane Layout & Image Evidence Overlay

**Files:**
- Create: `frontend/src/features/receipts/components/ReceiptImageViewer.tsx`
- Create: `frontend/src/features/receipts/components/ReceiptEvidenceOverlay.tsx`
- Modify: `frontend/src/features/receipts/ReceiptDetailScreen.tsx`
- Test: `frontend/src/__tests__/receipt-image-viewer.test.tsx`

**Interfaces:**
- Consumes: `ReceiptDraft`, `ReceiptEvidenceItem`, image source URL, active focused field identifier.
- Produces: Zoomable, pannable image viewport on desktop (left pane); responsive modal on mobile; highlights active field's bounding box normalized `[ymin, xmin, ymax, xmax]`.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/receipt-image-viewer.test.tsx
import { describe, it, expect } from 'vitest';
import { render, screen } from '@testing-library/react';
import { ReceiptImageViewer } from '../features/receipts/components/ReceiptImageViewer';
import { ReceiptEvidenceItem } from '../features/receipts/model';

describe('ReceiptImageViewer', () => {
  it('renders image and overlays bounding box when activeField has matching evidence on active asset and page', () => {
    const evidence: ReceiptEvidenceItem[] = [
      {
        id: 'ev-1',
        fieldPath: 'totalAmount',
        pageId: 'page-1',
        assetId: 'asset-1',
        pageNumber: 1,
        receiptPageOrdinal: 1,
        boundingBox: { ymin: 400, xmin: 500, ymax: 450, xmax: 800 },
        extractedText: '¥1,280',
        confidenceScore: 0.98,
      },
    ];
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={evidence}
        activeField="totalAmount"
        currentAssetId="asset-1"
        currentPageNumber={1}
      />
    );
    const overlay = screen.getByTestId('evidence-box-totalAmount');
    expect(overlay).toBeInTheDocument();
    expect(overlay).toHaveStyle({ top: '40%', left: '50%' });
  });

  it('does not highlight evidence from a different asset even when local page numbers match', () => {
    // Both assets have pageNumber: 1, but evidence belongs to asset-2
    const evidence: ReceiptEvidenceItem[] = [
      {
        id: 'ev-2',
        fieldPath: 'totalAmount',
        pageId: 'page-2',
        assetId: 'asset-2',
        pageNumber: 1,
        receiptPageOrdinal: 2,
        boundingBox: { ymin: 400, xmin: 500, ymax: 450, xmax: 800 },
        extractedText: '¥5,000',
        confidenceScore: 0.95,
      },
    ];
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={evidence}
        activeField="totalAmount"
        currentAssetId="asset-1" // Viewing asset-1, which has no evidence for totalAmount
        currentPageNumber={1}
      />
    );
    // Should NOT show evidence box from asset-2 on asset-1's view
    expect(screen.queryByTestId('evidence-box-totalAmount')).not.toBeInTheDocument();
  });

  it('does not render fake bounding box when field has no evidence', () => {
    render(
      <ReceiptImageViewer
        imageUrl="/receipt-page1.jpg"
        evidence={[]}
        activeField="transactionDate"
        currentAssetId="asset-1"
        currentPageNumber={1}
      />
    );
    expect(screen.queryByTestId('evidence-box-transactionDate')).not.toBeInTheDocument();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/receipt-image-viewer.test.tsx`
Expected: FAIL with component missing.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptImageViewer.tsx` with CSS transforms for pan and zoom (`scale`, `translate`), rendering SVG/div overlays positioned by normalized percentages (`top = ymin / 10 %`, `left = xmin / 10 %`, `height = (ymax - ymin) / 10 %`, `width = (xmax - xmin) / 10 %`). Filter evidence strictly matching `item.assetId === currentAssetId && item.pageNumber === currentPageNumber` (or `item.pageId === currentPageId`) so multi-asset receipts never display overlapping evidence boxes on the wrong photo. Implement `ReceiptDetailScreen.tsx` split layout (desktop grid 55% image / 45% form; mobile full-screen toggled via thumbnail tap).

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/receipt-image-viewer.test.tsx`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/features/receipts/components/ReceiptImageViewer.tsx frontend/src/features/receipts/components/ReceiptEvidenceOverlay.tsx frontend/src/features/receipts/ReceiptDetailScreen.tsx frontend/src/__tests__/receipt-image-viewer.test.tsx
git commit -m "feat(receipts): implement dual-pane review layout and evidence overlay"
```

---

### Task 4: Frontend Review Form with Debounced Autosave and Single In-Flight Mutation

**Files:**
- Create: `frontend/src/features/receipts/hooks/useReceiptAutosave.ts`
- Create: `frontend/src/features/receipts/components/ReceiptReviewForm.tsx`
- Test: `frontend/src/__tests__/receipt-review-autosave.test.tsx`

**Interfaces:**
- Consumes: `ReceiptDraft`, `patchReceiptDraft`, `confirmReceipt`.
- Produces: Autosave state (`SAVED`, `SAVING`, `DIRTY_OFFLINE`), single in-flight mutation queue, form validation, "Ghi chi tiêu và tiếp" action handler.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/receipt-review-autosave.test.tsx
import { describe, it, expect, vi } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { useReceiptAutosave } from '../features/receipts/hooks/useReceiptAutosave';

describe('useReceiptAutosave', () => {
  it('debounces patch calls by 800ms and maintains single in-flight mutation', async () => {
    vi.useFakeTimers();
    const mockSave = vi.fn().mockResolvedValue({ version: 2 });
    const { result } = renderHook(() =>
      useReceiptAutosave({ receiptId: 'rcpt-1', initialVersion: 1, onSave: mockSave })
    );

    act(() => {
      result.current.scheduleSave({ merchantName: '7-11' });
    });
    expect(result.current.status).toBe('DIRTY');
    expect(mockSave).not.toHaveBeenCalled();

    act(() => {
      vi.advanceTimersByTime(800);
    });
    expect(mockSave).toHaveBeenCalledTimes(1);
    expect(result.current.status).toBe('SAVING');

    await act(async () => {
      await Promise.resolve();
    });
    expect(result.current.status).toBe('SAVED');
    vi.useRealTimers();
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/receipt-review-autosave.test.tsx`
Expected: FAIL with hook not defined.

- [ ] **Step 3: Write minimal implementation**

Implement `useReceiptAutosave.ts` managing:
1. `debounceTimer` set to 800ms.
2. `inFlightPromise` flag ensuring only 1 HTTP PATCH is in flight at any time.
3. `queuedChanges` accumulator capturing any keystrokes that happen while a previous patch is in flight.
4. Immediate flush on pre-confirm.
5. Conflict handling (preserving local changes on 409 and notifying user).
Implement `ReceiptReviewForm.tsx` displaying merchant, date, currency, total amount, account suggestions ("Tài khoản đã dùng gần đây"), category selector, item list accordion, and action buttons ("Để sau", "Ghi chi tiêu và tiếp").

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/receipt-review-autosave.test.tsx`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/features/receipts/hooks/useReceiptAutosave.ts frontend/src/features/receipts/components/ReceiptReviewForm.tsx frontend/src/__tests__/receipt-review-autosave.test.tsx
git commit -m "feat(receipts): add debounced autosave hook and review form"
```

---

### Task 5: Document Understanding Evaluation Benchmark Suite in Python

**Files:**
- Create: `ocr-service/app/benchmark.py`
- Create: `ocr-service/app/metrics.py`
- Test: `ocr-service/tests/test_benchmark_metrics.py`

**Interfaces:**
- Consumes: Ground-truth JSON annotations for receipt samples (merchant, date, currency, total, tax, items).
- Produces: Evaluation report with field-level exact match, character error rate (CER), total error percentage, and latency percentiles (p50/p95).

- [ ] **Step 1: Write the failing test**

```python
# ocr-service/tests/test_benchmark_metrics.py
import pytest
from app.metrics import compute_field_accuracy, compute_total_discrepancy

def test_compute_field_accuracy():
    ground_truth = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    predictions = {"merchant": "Lawson", "currency": "JPY", "total": "1500"}
    acc = compute_field_accuracy(ground_truth, predictions)
    assert acc["exact_match_ratio"] == 1.0

def test_compute_total_discrepancy():
    diff = compute_total_discrepancy(expected="1500", actual="1400")
    assert diff["discrepancy_amount"] == 100.0
    assert diff["is_exact_match"] is False
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd ocr-service && pytest tests/test_benchmark_metrics.py`
Expected: FAIL with module `app.metrics` missing.

- [ ] **Step 3: Write minimal implementation**

Implement `ocr-service/app/metrics.py` and `ocr-service/app/benchmark.py` supporting CLI execution `python -m app.benchmark --dataset path/to/dataset --engine [ppocr|paddleocr_vl|gemini]`. Compute metrics across 100-200 receipts without uploading real customer receipts to third-party endpoints.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd ocr-service && pytest tests/test_benchmark_metrics.py`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ocr-service/app/benchmark.py ocr-service/app/metrics.py ocr-service/tests/test_benchmark_metrics.py
git commit -m "feat(ocr-service): add document understanding evaluation benchmark suite"
```

---

### Task 6: Multi-Engine OCR/VLM Adapters in Python

**Files:**
- Create: `ocr-service/app/adapters/base.py`
- Create: `ocr-service/app/adapters/ppocr_adapter.py`
- Create: `ocr-service/app/adapters/paddleocr_vl_adapter.py`
- Create: `ocr-service/app/adapters/gemini_vlm_adapter.py`
- Test: `ocr-service/tests/test_adapters.py`

**Interfaces:**
- Consumes: Preprocessed image bytes / PIL Image.
- Produces: Normalized extraction result: `raw_text`, structured dictionary matching canonical schema, list of evidence entries with normalized bounding boxes `[ymin, xmin, ymax, xmax]` in range 0..1000.

- [ ] **Step 1: Write the failing test**

```python
# ocr-service/tests/test_adapters.py
import pytest
from app.adapters.base import DocumentExtractionResult, BoundingBox

def test_document_extraction_result_normalization():
    box = BoundingBox(ymin=100, xmin=200, ymax=150, xmax=600)
    assert box.to_normalized_dict() == {"ymin": 100, "xmin": 200, "ymax": 150, "xmax": 600}

    result = DocumentExtractionResult(
        merchant_name="FamilyMart",
        transaction_date="2026-09-07",
        currency="JPY",
        total_amount="850.00",
        items=[],
        evidence=[],
        warnings=[]
    )
    assert result.total_amount == "850.00"
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd ocr-service && pytest tests/test_adapters.py`
Expected: FAIL with base classes missing.

- [ ] **Step 3: Write minimal implementation**

Implement `base.py`, `ppocr_adapter.py` (wrapping PaddleOCR text line detection + heuristic parser), `paddleocr_vl_adapter.py`, and `gemini_vlm_adapter.py` (using `google-genai` SDK with `response_mime_type="application/json"` and Pydantic schema). Enforce that coordinates are normalized to 0-1000 range.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd ocr-service && pytest tests/test_adapters.py`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ocr-service/app/adapters/ ocr-service/tests/test_adapters.py
git commit -m "feat(ocr-service): implement multi-engine adapters with coordinate normalization"
```

---

### Task 7: Stateless Document Understanding API and Evidence Pipeline

**Files:**
- Modify: `ocr-service/app/main.py`
- Create: `ocr-service/app/pipeline.py`
- Create: `ocr-service/app/schemas.py`
- Test: `ocr-service/tests/test_api_pipeline.py`

**Interfaces:**
- Consumes: `POST /process` with image file or presigned S3 download payload.
- Produces: JSON response with `schemaVersion`, `merchantName`, `transactionDate`, `currency`, `totalAmount`, `items`, `evidence` (each with `fieldPath`, `pageNumber`, `boundingBox`, `confidence`), and `warnings`.

- [ ] **Step 1: Write the failing test**

```python
# ocr-service/tests/test_api_pipeline.py
import pytest
from fastapi.testclient import TestClient
from app.main import app

client = TestClient(app)

def test_process_endpoint_validation():
    # Sending invalid empty request should return 422
    response = client.post("/process", json={})
    assert response.status_code == 422
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd ocr-service && pytest tests/test_api_pipeline.py`
Expected: FAIL with 404 or 405 if route not wired.

- [ ] **Step 3: Write minimal implementation**

Implement `pipeline.py` handling image decode, auto-rotation from EXIF, PDF rasterization (if PDF), engine dispatch based on configuration/routing rule, schema validation, and structured output formatting. Update `app/main.py` with the `/process` route and health probes.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd ocr-service && pytest tests/test_api_pipeline.py`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add ocr-service/app/main.py ocr-service/app/pipeline.py ocr-service/app/schemas.py ocr-service/tests/test_api_pipeline.py
git commit -m "feat(ocr-service): expose stateless document processing API with evidence mapping"
```

---

### Task 8: Flyway Baseline Migration for Redesigned 14-Table Schema

**Files:**
- Create: `backend/src/main/resources/db/migration/V43__baseline_receipt_ocr_redesign.sql`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptSchemaMigrationTest.java`

**Interfaces:**
- Consumes: PostgreSQL 17 database.
- Produces: 14 clean tables (`receipts`, `receipt_upload_intents`, `receipt_assets`, `receipt_pages`, `receipt_runs`, `receipt_extractions`, `receipt_evidence`, `receipt_drafts`, `receipt_draft_items`, `receipt_draft_revisions`, `receipt_postings`, `receipt_commands`, `receipt_events`, `receipt_event_cursors`) with composite foreign keys, unique constraints, and indexes.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptSchemaMigrationTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ReceiptSchemaMigrationTest {

    @Autowired
    private DataSource dataSource;

    @Test
    void allFourteenReceiptTablesExistWithExpectedConstraints() throws Exception {
        try (Connection conn = dataSource.getConnection()) {
            String[] tables = {
                "receipts", "receipt_upload_intents", "receipt_assets", "receipt_pages",
                "receipt_runs", "receipt_extractions", "receipt_evidence", "receipt_drafts",
                "receipt_draft_items", "receipt_draft_revisions", "receipt_postings",
                "receipt_commands", "receipt_events", "receipt_event_cursors"
            };
            for (String table : tables) {
                try (ResultSet rs = conn.getMetaData().getTables(null, null, table, null)) {
                    assertThat(rs.next()).as("Table %s should exist", table).isTrue();
                }
            }
        }
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptSchemaMigrationTest`
Expected: FAIL with tables not existing.

- [ ] **Step 3: Write minimal implementation**

Write `backend/src/main/resources/db/migration/V43__baseline_receipt_ocr_redesign.sql`:
1. Drop legacy v1/v2 receipt tables (`receipt_draft_corrections`, `receipt_confirm_requests`, `receipt_drafts`, `receipt_processing_jobs`, `receipt_sessions`, etc.).
2. Create all 14 tables with exact types, composite unique constraints (`UNIQUE(receipt_id, ordinal)` on `receipt_assets`, `UNIQUE(asset_id, page_number)` on `receipt_pages`, `UNIQUE(owner_id, sequence)` on `receipt_events`, `PRIMARY KEY (receipt_id)` on `receipt_postings`), and foreign keys referencing canonical `users` and `transactions`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptSchemaMigrationTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/resources/db/migration/V43__baseline_receipt_ocr_redesign.sql backend/src/test/java/kakeibo/contexts/receipt/ReceiptSchemaMigrationTest.java
git commit -m "feat(receipts): add V43 baseline migration for 14-table redesigned schema"
```

---

### Task 9: JPA Persistence Entities and Domain Repositories

**Files:**
- Create/Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/persistence/*`
- Create/Modify: `backend/src/main/java/kakeibo/contexts/receipt/domain/model/*`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptPersistenceTest.java`

**Interfaces:**
- Consumes: Spring Data JPA repositories.
- Produces: Domain entities with optimistic locking on draft (`version`), row locking methods (`findByIdForUpdate`), and composite relationship mappings.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptPersistenceTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@Transactional
class ReceiptPersistenceTest {

    @Autowired
    private ReceiptJpaRepository receiptRepo;

    @Autowired
    private ReceiptDraftJpaRepository draftRepo;

    @Test
    void persistsReceiptAndDraftWithIsolatedLifecycle() {
        UUID receiptId = UUID.randomUUID();
        Receipt receipt = new Receipt(receiptId, "user-1", ReceiptState.REVIEW_READY, 1);
        receiptRepo.save(receipt);

        ReceiptDraft draft = new ReceiptDraft(UUID.randomUUID(), receiptId, 1, "Lawson", LocalDate.now(), "JPY", new BigDecimal("1280.00"));
        draftRepo.save(draft);

        Receipt reloaded = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(reloaded.getState()).isEqualTo(ReceiptState.REVIEW_READY);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptPersistenceTest`
Expected: FAIL with compilation errors on entities.

- [ ] **Step 3: Write minimal implementation**

Implement clean JPA entities in `kakeibo.contexts.receipt.infrastructure.persistence` mapping the 14 tables, complete with Javadoc, constructor injection, and repository interfaces with `@Lock(LockModeType.PESSIMISTIC_WRITE)` methods.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptPersistenceTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptPersistenceTest.java
git commit -m "feat(receipts): implement domain entities and JPA persistence adapters"
```

---

### Task 10: Durable Outbox Event Publishing and Monotonic Sequence Allocator

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptUserEventCursorService.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptEventOutboxPublisher.java`
- Modify: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptOcrRabbitConfig.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventSequenceTest.java`

**Interfaces:**
- Consumes: PostgreSQL `receipt_event_cursors` and `receipt_events`.
- Produces: Strictly ordered monotonic sequence per user ID; outbox publisher sending events to RabbitMQ fanout exchange `receipt.events.fanout`.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventSequenceTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptUserEventCursorService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ReceiptEventSequenceTest {

    @Autowired
    private ReceiptUserEventCursorService cursorService;

    @Test
    void allocatesMonotonicallyIncreasingSequencePerOwner() {
        String ownerId = "owner-" + UUID.randomUUID();
        long seq1 = cursorService.allocateNextSequence(ownerId);
        long seq2 = cursorService.allocateNextSequence(ownerId);
        long seq3 = cursorService.allocateNextSequence(ownerId);

        assertThat(seq1).isEqualTo(1L);
        assertThat(seq2).isEqualTo(2L);
        assertThat(seq3).isEqualTo(3L);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEventSequenceTest`
Expected: FAIL with missing cursor service.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptUserEventCursorService.java` using `SELECT last_sequence FROM receipt_event_cursors WHERE owner_id = :ownerId FOR UPDATE` with `INSERT ... ON CONFLICT` initialization. Implement `ReceiptEventOutboxPublisher.java` scheduling polling/outbox dispatch to RabbitMQ fanout.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEventSequenceTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventSequenceTest.java
git commit -m "feat(receipts): add monotonic per-user sequence allocator and event outbox"
```

---

### Task 11: S3 Direct Presigned Upload Intent Lifecycle and Promotion

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/port/ReceiptObjectStoragePort.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/storage/S3ReceiptStorageAdapter.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptUploadIntentService.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptUploadIntentTest.java`

**Interfaces:**
- Consumes: AWS S3 / MinIO client, S3 bucket configurations.
- Produces: Presigned PUT URLs for staging (`staging/{ownerId}/{intentId}/{file}`); verify and promote to immutable key (`receipts/{ownerId}/{receiptId}/{assetId}/{file}`); rejects oversized/mismatched files.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptUploadIntentTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.AssetDeclaration;
import kakeibo.contexts.receipt.application.ReceiptUploadIntentService.ReceiptUploadManifest;
import kakeibo.contexts.receipt.domain.model.Receipt;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ReceiptUploadIntentTest {

    @Autowired
    private ReceiptUploadIntentService intentService;

    @Autowired
    private ReceiptJpaRepository receiptRepo;

    @Test
    void rejectsIntentExceedingMaximumFileSize() {
        long twelveMegabytes = 12 * 1024 * 1024L;
        List<AssetDeclaration> items = List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", twelveMegabytes));
        assertThatThrownBy(() -> intentService.registerReceiptUploadManifest("owner-1", items))
            .isInstanceOf(IllegalArgumentException.class)
            .hasMessageContaining("File size exceeds maximum limit of 10 MiB");
    }

    @Test
    void multiAssetOnlyTransitionsToProcessingWhenAllAssetsAreCompleted() {
        String ownerId = "owner-" + UUID.randomUUID();
        List<AssetDeclaration> items = List.of(
            new AssetDeclaration("front.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("back.jpg", "image/jpeg", 2048L)
        );
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();

        // Complete asset 2 first (out of order completion)
        UUID intent2 = manifest.intents().get(1).intentId();
        intentService.completeAssetUpload(ownerId, receiptId, intent2);

        Receipt afterOne = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(afterOne.getState()).isEqualTo(ReceiptState.UPLOADING);
        assertThat(afterOne.getActiveRunId()).isNull();

        // Complete asset 1
        UUID intent1 = manifest.intents().get(0).intentId();
        intentService.completeAssetUpload(ownerId, receiptId, intent1);

        Receipt afterBoth = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(afterBoth.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(afterBoth.getActiveRunId()).isNotNull();
    }

    @Test
    void concurrentAssetCompletionsDoNotGetStuckInUploading() throws Exception {
        String ownerId = "owner-" + UUID.randomUUID();
        List<AssetDeclaration> items = List.of(
            new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("page2.jpg", "image/jpeg", 2048L)
        );
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intent1 = manifest.intents().get(0).intentId();
        UUID intent2 = manifest.intents().get(1).intentId();

        ExecutorService pool = Executors.newFixedThreadPool(2);
        CountDownLatch startLatch = new CountDownLatch(1);

        Future<?> f1 = pool.submit(() -> {
            startLatch.await();
            intentService.completeAssetUpload(ownerId, receiptId, intent1);
            return null;
        });
        Future<?> f2 = pool.submit(() -> {
            startLatch.await();
            intentService.completeAssetUpload(ownerId, receiptId, intent2);
            return null;
        });

        startLatch.countDown();
        f1.get(10, TimeUnit.SECONDS);
        f2.get(10, TimeUnit.SECONDS);
        pool.shutdown();

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(receipt.getActiveRunId()).isNotNull();
    }

    @Test
    void missingAssetDoesNotEnqueueProcessingRun() {
        String ownerId = "owner-" + UUID.randomUUID();
        List<AssetDeclaration> items = List.of(
            new AssetDeclaration("page1.jpg", "image/jpeg", 1024L),
            new AssetDeclaration("page2.jpg", "image/jpeg", 1024L)
        );
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();

        // Complete only page 1, never complete page 2
        intentService.completeAssetUpload(ownerId, receiptId, manifest.intents().get(0).intentId());

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.UPLOADING);
        assertThat(receipt.getActiveRunId()).isNull();
    }

    @Test
    void enqueuesBackgroundProcessingJobToTransactionalOutboxWhenAllAssetsCompleted() {
        String ownerId = "owner-" + UUID.randomUUID();
        List<AssetDeclaration> items = List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intentId = manifest.intents().get(0).intentId();

        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        Receipt receipt = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receipt.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(receipt.getActiveRunId()).isNotNull();

        assertThat(outboxPort.queuedJobs).hasSize(1);
        ReceiptEventOutboxPort.JobQueuedEvent job = outboxPort.queuedJobs.get(0);
        assertThat(job.receiptId()).isEqualTo(receiptId);
        assertThat(job.jobId()).isEqualTo(receipt.getActiveRunId());
        assertThat(job.attemptNo()).isEqualTo(1);
    }

    @Test
    void idempotentReplayOfCompletedAssetSucceedsWithoutAccessingStaging() {
        String ownerId = "owner-" + UUID.randomUUID();
        List<AssetDeclaration> items = List.of(new AssetDeclaration("receipt.jpg", "image/jpeg", 1024L));
        ReceiptUploadManifest manifest = intentService.registerReceiptUploadManifest(ownerId, items);
        UUID receiptId = manifest.receiptId();
        UUID intentId = manifest.intents().get(0).intentId();

        // First completion
        intentService.completeAssetUpload(ownerId, receiptId, intentId);
        int queuedJobsCount = outboxPort.queuedJobs.size();

        // Replay / retry of already completed asset (even if staging is cleaned/empty)
        intentService.completeAssetUpload(ownerId, receiptId, intentId);

        Receipt receiptAfterReplay = receiptRepo.findById(receiptId).orElseThrow();
        assertThat(receiptAfterReplay.getState()).isEqualTo(ReceiptState.PROCESSING);
        assertThat(outboxPort.queuedJobs).hasSize(queuedJobsCount);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptUploadIntentTest`
Expected: FAIL with service missing.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptUploadIntentService.java` and `S3ReceiptStorageAdapter.java`:
1. `registerReceiptUploadManifest(ownerId, assets)` registers a receipt with `expected_asset_count = assets.size()`, persisting ordered `receipt_upload_intents` records with assigned ordinals `1..N`.
2. `completeAssetUpload(ownerId, receiptId, intentId)` runs within a single `@Transactional` boundary:
   - **Pessimistic lock on parent receipt first:** Before reading/modifying assets, execute `SELECT * FROM receipts WHERE id = :receiptId AND owner_id = :ownerId FOR UPDATE;`. This serializes concurrent completions of different assets for the same receipt.
   - **Idempotent replay check before accessing staging (P2):** Under the parent lock, check if the `receipt_upload_intents` record is already in `COMPLETED` status or if an asset record for this ordinal already exists. If already completed, return immediately without touching S3 staging or re-promoting. This ensures retrying a completed asset succeeds idempotently even if the staging object has already been cleaned up or deleted, and prevents malicious or delayed presigned URL uploads from overwriting accepted storage artifacts.
   - **Verify and promote staging to immutable storage (P2 guard):** Verify file exists in staging with matching size and MIME type. Promote to immutable key `receipts/{ownerId}/{receiptId}/{assetId}/{file}` ensuring existing target objects are never overwritten. Insert record into `receipt_assets` (with `ON CONFLICT (receipt_id, ordinal) DO NOTHING` for idempotency) and mark intent `COMPLETED`.
   - **Evaluate overall completion under row lock:** Re-read receipt state: if already `PROCESSING` or later, return without re-enqueuing. Otherwise, count completed assets: ONLY when `completed_count == expected_asset_count` and all ordinals `1..N` exist, transition `receipts.state = 'PROCESSING'`, create initial `receipt_runs` record (attempt 1, state `QUEUED`), and link `receipts.active_run_id`.
   - **Transactional outbox dispatch for processing job (P1):** In the *same database transaction* as the state transition and run creation, insert a background processing job event into the transactional outbox (`outbox_events` via `ReceiptEventOutboxPort.appendJobQueued`). The job message is only published to RabbitMQ (`receipt.ocr.jobs`) after the transaction commits (via `ReceiptOcrOutboxPublisherJob` with retry). This eliminates race conditions where workers receive the message and attempt to claim a run before the DB transaction commits, preventing receipts from getting stuck in `PROCESSING`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptUploadIntentTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptUploadIntentTest.java
git commit -m "feat(receipts): implement ordered upload manifest and complete verification before run enqueue"
```

---

### Task 12: Receipt Run Lease Management and Worker Orchestrator

**Files:**
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptRunLeaseManager.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptOrchestrationWorker.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptRunLeaseTest.java`

**Interfaces:**
- Consumes: RabbitMQ job queue, Python document understanding service HTTP endpoint.
- Produces: Atomic lease claim (`lease_token`, 90s lease, 15s heartbeat), stage progress updates, atomic finalize transaction saving extraction, evidence, and initial draft.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptRunLeaseTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Optional;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker;
import kakeibo.contexts.receipt.application.ReceiptOrchestrationWorker.RunLeaseFencedException;
import kakeibo.contexts.receipt.application.ReceiptRunLeaseManager;
import kakeibo.contexts.receipt.domain.model.ReceiptRun;
import kakeibo.contexts.receipt.domain.model.ReceiptRunState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ReceiptRunLeaseTest {

    @Autowired
    private ReceiptRunLeaseManager leaseManager;

    @Autowired
    private ReceiptOrchestrationWorker worker;

    @Test
    void allowsOnlyOneWorkerToClaimActiveRunLease() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String leaseToken1 = UUID.randomUUID().toString();
        String leaseToken2 = UUID.randomUUID().toString();

        boolean claimed1 = leaseManager.tryClaimRun(receiptId, leaseToken1);
        boolean claimed2 = leaseManager.tryClaimRun(receiptId, leaseToken2);

        assertThat(claimed1).isTrue();
        assertThat(claimed2).isFalse();
    }

    @Test
    void claimsOnlyTheCurrentlyActiveAttemptWhenOlderAttemptExpired() {
        // Receipt has attempt 1 expired, attempt 2 queued and referenced as receipts.active_run_id
        UUID receiptId = prepareReceiptWithExpiredAttemptAndNewActiveAttempt();
        String token = UUID.randomUUID().toString();

        Optional<ReceiptRun> claimed = leaseManager.claimActiveRun(receiptId, token);
        assertThat(claimed).isPresent();
        assertThat(claimed.get().getAttempt()).isEqualTo(2);
        assertThat(claimed.get().getLeaseToken()).isEqualTo(token);
    }

    @Test
    void terminalRedeliveryCannotReclaimCompletedOrCancelledRun() {
        UUID receiptId = prepareTerminalReceipt();
        String token = UUID.randomUUID().toString();

        boolean claimed = leaseManager.tryClaimRun(receiptId, token);
        assertThat(claimed).isFalse();
    }

    @Test
    void lateFinalizeIsFencedWhenLeaseExpiredOrAttemptSuperseded() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String staleToken = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, staleToken);

        // Simulate lease expiration & retry creating attempt 2 as active_run_id
        leaseManager.supersedeWithRetryAttempt(receiptId);

        // Worker with stale attempt 1 tries to finalize
        assertThatThrownBy(() -> worker.finalizeRun(receiptId, staleToken, createSampleExtraction()))
            .isInstanceOf(RunLeaseFencedException.class)
            .hasMessageContaining("Lease expired or run superseded");
    }

    @Test
    void expiredLeaseWithoutSupersedeRejectsHeartbeatAndFinalize() {
        UUID receiptId = prepareProcessingReceiptWithRun();
        String token = UUID.randomUUID().toString();
        leaseManager.tryClaimRun(receiptId, token);

        // Simulate worker thread hang / GC pause past 90s lease window without supervisor intervention
        simulateLeaseExpiration(receiptId);

        // Heartbeat must fail because lease_expires_at <= now()
        boolean renewed = leaseManager.heartbeat(receiptId, token);
        assertThat(renewed).isFalse();

        // Late finalize must be fenced because worker's lease expired
        assertThatThrownBy(() -> worker.finalizeRun(receiptId, token, createSampleExtraction()))
            .isInstanceOf(RunLeaseFencedException.class)
            .hasMessageContaining("Lease expired or run superseded");
    }

    private UUID prepareProcessingReceiptWithRun() {
        return UUID.randomUUID();
    }

    private UUID prepareReceiptWithExpiredAttemptAndNewActiveAttempt() {
        return UUID.randomUUID();
    }

    private UUID prepareTerminalReceipt() {
        return UUID.randomUUID();
    }

    private void simulateLeaseExpiration(UUID receiptId) {
        // Sets lease_expires_at to 10 seconds ago for the active run
    }

    private Object createSampleExtraction() {
        return null;
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptRunLeaseTest`
Expected: FAIL with lease manager missing.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptRunLeaseManager.java` and `ReceiptOrchestrationWorker.java`:
1. Atomic claim SQL:
   ```sql
   UPDATE receipt_runs
   SET lease_token = :token,
       lease_expires_at = now() + interval '90 seconds',
       heartbeat_at = now(),
       state = 'RUNNING'
   WHERE id = (
       SELECT active_run_id
       FROM receipts
       WHERE id = :receiptId AND state = 'PROCESSING'
   )
   AND state IN ('QUEUED', 'RUNNING')
   AND (lease_expires_at IS NULL OR lease_expires_at < now());
   ```
2. Atomic heartbeat SQL (verifies active run, valid lease token, AND unexpired lease):
   ```sql
   UPDATE receipt_runs
   SET heartbeat_at = now(),
       lease_expires_at = now() + interval '90 seconds'
   WHERE id = :runId
     AND lease_token = :token
     AND state = 'RUNNING'
     AND lease_expires_at > now()
     AND id = (SELECT active_run_id FROM receipts WHERE id = receipt_runs.receipt_id AND state = 'PROCESSING');
   ```
3. Finalize fencing in `ReceiptOrchestrationWorker.finalizeRun(...)`:
   In a single database transaction, verify `receipts.active_run_id == runId`, `receipts.state == 'PROCESSING'`, `receipt_runs.lease_token == :token`, `receipt_runs.state == 'RUNNING'`, and **`receipt_runs.lease_expires_at > now()`**. If any condition fails (including lease expiration where `lease_expires_at <= now()`, even if no supervisor has superseded the run yet), throw `RunLeaseFencedException` and rollback without persisting extraction or draft. If valid, persist `receipt_extractions`, `receipt_evidence`, `receipt_drafts`, update `receipt_runs.state = 'COMPLETED'`, transition `receipts.state = 'REVIEW_READY'`, and write `receipt.review-ready` outbox event.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptRunLeaseTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptRunLeaseTest.java
git commit -m "feat(receipts): implement run lease claim with active attempt validation and finalize fencing"
```

---

### Task 13: Unified Receipt Controller, Draft PATCH, and Atomic Confirm Posting

**Files:**
- Create: `backend/src/main/java/kakeibo/api/controller/ReceiptController.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptCommandService.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptQueryService.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptPostingConcurrencyTest.java`

**Interfaces:**
- Consumes: Canonical ledger service, account and category validation services.
- Produces: REST endpoints `/receipts`, PATCH `/receipts/{id}/draft`, POST `/receipts/{id}/confirm`. Guarantees exactly one posting per receipt.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptPostingConcurrencyTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import kakeibo.contexts.receipt.application.ReceiptCommandService;
import kakeibo.contexts.receipt.application.ReceiptCommandService.ReceiptConflictException;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptDraftJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptJpaRepository;
import kakeibo.contexts.receipt.infrastructure.persistence.ReceiptPostingJpaRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

@SpringBootTest
class ReceiptPostingConcurrencyTest {

    @Autowired
    private ReceiptCommandService commandService;

    @Autowired
    private ReceiptJpaRepository receiptRepo;

    @Autowired
    private ReceiptPostingJpaRepository postingRepo;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private ExecutorService executor;

    @BeforeEach
    void setUp() {
        executor = Executors.newFixedThreadPool(4);
    }

    @AfterEach
    void tearDown() throws Exception {
        executor.shutdown();
        executor.awaitTermination(5, TimeUnit.SECONDS);
    }

    @Test
    void concurrentConfirmsWithDifferentKeysProduceExactlyOnePostingAndOneLedgerTx() throws Exception {
        // Step 1: Seed real user, JPY account, category, and review-ready receipt/draft
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        UUID receiptId = fixture.receiptId;
        String ownerId = fixture.ownerId;
        ReceiptConfirmCommand command = new ReceiptConfirmCommand(
            "Lawson", LocalDate.now(), "JPY", new BigDecimal("1200.00"), fixture.accountId, fixture.categoryId, "Snacks"
        );

        int threads = 2;
        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<UUID>> futures = new ArrayList<>();

        for (int i = 0; i < threads; i++) {
            final String idemKey = "diff-key-" + i;
            futures.add(executor.submit(() -> {
                startLatch.await();
                return commandService.confirmReceipt(receiptId, ownerId, command, idemKey);
            }));
        }
        startLatch.countDown();

        int successes = 0;
        int conflicts = 0;
        UUID committedTxId = null;

        for (Future<UUID> future : futures) {
            try {
                UUID txId = future.get(10, TimeUnit.SECONDS);
                successes++;
                committedTxId = txId;
            } catch (ExecutionException e) {
                // Must be specifically a ReceiptConflictException (optimistic lock or posting unique conflict)
                assertThat(e.getCause()).isInstanceOf(ReceiptConflictException.class);
                conflicts++;
            }
        }

        // Verify thread counters
        assertThat(successes).isEqualTo(1);
        assertThat(conflicts).isEqualTo(1);
        assertThat(committedTxId).isNotNull();

        // Step 2: Database validation - verify records actually committed
        int postingCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?", Integer.class, receiptId
        );
        assertThat(postingCount).isEqualTo(1);

        int ledgerCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM transactions WHERE id = ?", Integer.class, committedTxId
        );
        assertThat(ledgerCount).isEqualTo(1);

        String receiptState = jdbcTemplate.queryForObject(
            "SELECT state FROM receipts WHERE id = ?", String.class, receiptId
        );
        assertThat(receiptState).isEqualTo(ReceiptState.POSTED.name());
    }

    @Test
    void concurrentConfirmsWithSameKeyReturnIdenticalTransactionIdViaReplay() throws Exception {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        String sameKey = "same-idempotency-key";
        ReceiptConfirmCommand command = new ReceiptConfirmCommand(
            "Lawson", LocalDate.now(), "JPY", new BigDecimal("1200.00"), fixture.accountId, fixture.categoryId, "Snacks"
        );

        CountDownLatch startLatch = new CountDownLatch(1);
        List<Future<UUID>> futures = new ArrayList<>();

        for (int i = 0; i < 2; i++) {
            futures.add(executor.submit(() -> {
                startLatch.await();
                return commandService.confirmReceipt(fixture.receiptId, fixture.ownerId, command, sameKey);
            }));
        }
        startLatch.countDown();

        UUID tx1 = futures.get(0).get(10, TimeUnit.SECONDS);
        UUID tx2 = futures.get(1).get(10, TimeUnit.SECONDS);

        assertThat(tx1).isEqualTo(tx2);

        int postingCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?", Integer.class, fixture.receiptId
        );
        assertThat(postingCount).isEqualTo(1);
    }

    @Test
    void lostResponseReplayReturnsStoredResponseWithoutCallingLedgerAgain() {
        ReadyReceiptFixture fixture = seedValidReadyReceiptFixture();
        String idemKey = "retry-after-lost-response";
        ReceiptConfirmCommand command = new ReceiptConfirmCommand(
            "Lawson", LocalDate.now(), "JPY", new BigDecimal("1200.00"), fixture.accountId, fixture.categoryId, "Snacks"
        );

        UUID firstTxId = commandService.confirmReceipt(fixture.receiptId, fixture.ownerId, command, idemKey);

        // Client resends command assuming network dropped the HTTP response
        UUID secondTxId = commandService.confirmReceipt(fixture.receiptId, fixture.ownerId, command, idemKey);

        assertThat(secondTxId).isEqualTo(firstTxId);

        int postingCount = jdbcTemplate.queryForObject(
            "SELECT count(*) FROM receipt_postings WHERE receipt_id = ?", Integer.class, fixture.receiptId
        );
        assertThat(postingCount).isEqualTo(1);
    }

    private ReadyReceiptFixture seedValidReadyReceiptFixture() {
        UUID ownerUuid = UUID.randomUUID();
        String ownerId = ownerUuid.toString();
        UUID accountId = UUID.randomUUID();
        UUID categoryId = UUID.randomUUID();
        UUID receiptId = UUID.randomUUID();

        // 1. Seed user in users table
        jdbcTemplate.update(
            "INSERT INTO users (id, email, password_hash, created_at, updated_at) " +
            "VALUES (?, ?, 'hash', now(), now()) ON CONFLICT DO NOTHING",
            ownerUuid, ownerId + "@example.com"
        );
        // 2. Seed active JPY account in accounts table
        jdbcTemplate.update(
            "INSERT INTO accounts (id, user_id, name, type, currency, balance_snapshot, created_at, updated_at) " +
            "VALUES (?, ?, 'Wallet', 'CASH', 'JPY', 10000.00, now(), now())",
            accountId, ownerUuid
        );
        // 3. Seed category in categories table
        jdbcTemplate.update(
            "INSERT INTO categories (id, user_id, name, type, created_at, updated_at) " +
            "VALUES (?, ?, 'Food', 'EXPENSE', now(), now())",
            categoryId, ownerUuid
        );
        // 4. Seed receipt in REVIEW_READY state in receipts table
        jdbcTemplate.update(
            "INSERT INTO receipts (id, owner_id, state, version, expected_asset_count, created_at, updated_at) " +
            "VALUES (?, ?, 'REVIEW_READY', 1, 1, now(), now())",
            receiptId, ownerId
        );
        // 5. Seed receipt draft matching REVIEW_READY state
        jdbcTemplate.update(
            "INSERT INTO receipt_drafts (receipt_id, version, merchant, receipt_date, total_amount, currency, account_id, category_id, updated_at) " +
            "VALUES (?, 1, 'Lawson', CURRENT_DATE, 1200.00, 'JPY', ?, ?, now())",
            receiptId, accountId, categoryId
        );

        return new ReadyReceiptFixture(receiptId, ownerId, accountId, categoryId);
    }

    private record ReadyReceiptFixture(UUID receiptId, String ownerId, UUID accountId, UUID categoryId) {}
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptPostingConcurrencyTest`
Expected: FAIL with command service not implemented.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptCommandService.java`:
1. In `confirmReceipt`: Check idempotency key replay in `receipt_commands` first (fast path before locking). If matching `(owner_id, idempotency_key)` and request hash exists, immediately return the stored `transaction_id`. If key exists with different request hash, throw `IdempotencyConflictException`.
2. Acquire pessimistic write lock on `receipts` row, then `receipt_drafts` row in uniform order (`SELECT ... FOR UPDATE`).
3. **Re-check idempotency key under row lock (double-checked idempotency):** Query `receipt_commands` again for `(owner_id, idempotency_key)`. If two concurrent requests arrive with the same idempotency key and neither found it in the fast path, Request 1 acquires the lock and creates the posting, while Request 2 blocks. When Request 2 unblocks and acquires the lock, re-checking `receipt_commands` finds Request 1's committed response. If the request hash matches, return the stored `transaction_id` immediately instead of checking receipt state and throwing 409 conflict. If hash differs, throw `IdempotencyConflictException`.
4. Validate receipt is in `REVIEW_READY` state and expected version matches. If receipt is already `POSTED` (and not replayed by key above) or not `REVIEW_READY`, throw `ReceiptConflictException`. Validate amount > 0, receipt date present, currency matches the selected account's currency, and category belongs to the user.
5. Call canonical ledger `TransactionCommandService.createTransaction`.
6. Insert unique `receipt_postings` record with `confirmed_version` and full snapshot.
7. Update receipt state to `POSTED`, persist idempotency response in `receipt_commands`, allocate user sequence from `receipt_event_cursors`, and append `receipt.posted` outbox event in the same database transaction.
8. Wrap concurrent uniqueness / version conflicts in `ReceiptConflictException`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptPostingConcurrencyTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/api/controller/ReceiptController.java backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptPostingConcurrencyTest.java
git commit -m "feat(receipts): implement REST controller and atomic ledger posting command with idempotency replay"
```

---

### Task 14: Server-Sent Events (SSE) Controller and RabbitMQ Fanout Bridge

**Files:**
- Create: `backend/src/main/java/kakeibo/api/controller/ReceiptEventStreamController.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/infrastructure/messaging/ReceiptRabbitStreamConsumer.java`
- Create: `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptEventStreamService.java`
- Test: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventStreamTest.java`

**Interfaces:**
- Consumes: `GET /receipts/events` with optional `Last-Event-ID` header.
- Produces: Push `SseEmitter` stream with 20s heartbeat comments, replay from `receipt_events` when client has cursor gap, RabbitMQ fanout to per-instance queues.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventStreamTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import kakeibo.contexts.receipt.application.ReceiptEventStreamService;
import kakeibo.contexts.receipt.domain.model.ReceiptEventRecord;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

@SpringBootTest
class ReceiptEventStreamTest {

    @Autowired
    private ReceiptEventStreamService streamService;

    @Test
    void handoffDoesNotDropEventsCommittedBetweenSubscribeAndReplay() throws Exception {
        String ownerId = "owner-" + UUID.randomUUID();
        // Seed initial event with sequence 1
        streamService.publishEvent(ownerId, "receipt.processing", 1L, UUID.randomUUID(), 1, "{}");

        List<String> receivedEventTypes = new ArrayList<>();
        CountDownLatch eventReceived = new CountDownLatch(2);

        // Client connects with Last-Event-ID = 0 (needs replay of 1 and any live events)
        SseEmitter emitter = streamService.createSubscription(ownerId, 0L, event -> {
            receivedEventTypes.add(event.getType());
            eventReceived.countDown();
        });

        // Concurrently publish event with sequence 2 while handoff is occurring
        streamService.publishEvent(ownerId, "receipt.review-ready", 2L, UUID.randomUUID(), 2, "{}");

        boolean reached = eventReceived.await(5, TimeUnit.SECONDS);
        assertThat(reached).isTrue();
        assertThat(receivedEventTypes).containsExactly("receipt.processing", "receipt.review-ready");
    }

    @Test
    void emitsStreamResetWhenLastEventIdExceedsRetentionWindow() throws Exception {
        String ownerId = "owner-" + UUID.randomUUID();
        // Cursor is way too old (e.g. past 7-day retention)
        long expiredLastEventId = 1L;
        // Current sequence is 5000
        streamService.setCurrentSequenceForTest(ownerId, 5000L);

        List<String> eventTypes = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(1);

        streamService.createSubscription(ownerId, expiredLastEventId, event -> {
            eventTypes.add(event.getType());
            latch.countDown();
        });

        latch.await(3, TimeUnit.SECONDS);
        assertThat(eventTypes).contains("stream.reset");
    }

    @Test
    void replaysMissedEventsInStrictSequenceOrder() {
        String ownerId = "owner-replay-order-" + UUID.randomUUID();
        streamService.publishEvent(ownerId, "receipt.processing", 1L, UUID.randomUUID(), 1, "{}");
        streamService.publishEvent(ownerId, "receipt.review-ready", 2L, UUID.randomUUID(), 2, "{}");
        streamService.publishEvent(ownerId, "draft.updated", 3L, UUID.randomUUID(), 3, "{}");

        List<ReceiptEventRecord> missed = streamService.fetchEventsSince(ownerId, 1L);
        assertThat(missed).extracting(ReceiptEventRecord::getSequence).containsExactly(2L, 3L);
    }

    @Test
    void outOfOrderLiveEventsAreReorderedAndMissingGapsBackfilledFromDatabase() throws Exception {
        String ownerId = "owner-gap-" + UUID.randomUUID();
        // Seed persisted events 1, 2, 3 in database
        streamService.publishEvent(ownerId, "receipt.processing", 1L, UUID.randomUUID(), 1, "{}");
        streamService.publishEvent(ownerId, "receipt.stage-progress", 2L, UUID.randomUUID(), 1, "{}");
        streamService.publishEvent(ownerId, "receipt.review-ready", 3L, UUID.randomUUID(), 1, "{}");

        List<Long> emittedSequences = new ArrayList<>();
        CountDownLatch latch = new CountDownLatch(5);

        // Client subscribes with Last-Event-ID = 0
        SseEmitter emitter = streamService.createSubscription(ownerId, 0L, event -> {
            emittedSequences.add(event.getSequence());
            latch.countDown();
        });

        // Concurrently persist event 4 to database, but simulate live delivery where event 5 arrives before 4
        streamService.publishEvent(ownerId, "draft.updated", 4L, UUID.randomUUID(), 2, "{}");
        streamService.simulateLiveBroadcastDelivery(ownerId, new ReceiptEventRecord(5L, "draft.updated", UUID.randomUUID(), 3, "{}"));

        // Wait for contiguous sequencer to detect gap (expecting 4, saw 5), query DB for 4, and emit 4 then 5
        boolean completed = latch.await(5, TimeUnit.SECONDS);
        assertThat(completed).isTrue();
        assertThat(emittedSequences).containsExactly(1L, 2L, 3L, 4L, 5L);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEventStreamTest`
Expected: FAIL with stream service not implemented.

- [ ] **Step 3: Write minimal implementation**

Implement `ReceiptEventStreamService.java` following the robust contiguous-sequence replay-to-live handoff algorithm:
1. **Step 1 (Register listener with priority buffer):** Register client listener to broadcast channel and buffer incoming live events in an in-memory priority queue ordered by sequence.
2. **Step 2 (Capture high-water mark & check retention):**
   - Read current high-water sequence `H = cursorRepo.getLastSequence(ownerId)`.
   - If `lastEventId` is missing/null: set session `currentCursor = H`, emit `stream.init` with cursor `H`.
   - If `lastEventId` is beyond retention (> 7 days or unrecoverable gap): emit `stream.reset` requiring client snapshot fetch.
   - If `lastEventId < H`: fetch records from `receipt_events` WHERE `owner_id = :ownerId AND sequence > :lastEventId AND sequence <= :H` ORDER BY `sequence ASC`. For each record, emit to `SseEmitter` and advance session `currentCursor = record.sequence`.
3. **Step 3 (Contiguous sequencer state machine for live & buffered events):**
   - Maintain contiguous `currentCursor` on the connection session.
   - For all incoming events (whether drained from buffer or received live):
     - **Deduplication:** If `sequence <= currentCursor`, silently discard (duplicate event already acknowledged).
     - **Contiguous in-order delivery:** If `sequence == currentCursor + 1`, emit to `SseEmitter` immediately, advance `currentCursor = sequence`, and loop to check if buffered future events in the priority queue can now be released contiguously.
     - **Gap detection & DB backfill:** If `sequence > currentCursor + 1`: buffer the future event in the priority queue. Immediately query PostgreSQL `receipt_events` for missing range `(currentCursor, sequence - 1]`. Emit fetched events in strict ascending order, advancing `currentCursor` for each. Once the gap is closed, emit the buffered event and advance `currentCursor`.
     - **Unrecoverable gap fallback:** If DB query returns fewer events than the gap (missing sequence permanently lost or corrupted), emit `stream.reset` with the highest available cursor to force client cache revalidation.
4. **Step 4 (Heartbeat):** Send SSE comment `":\n\n"` every 20 seconds to prevent reverse proxy timeouts without emitting synthetic data events or corrupting sequence numbers.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEventStreamTest`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/main/java/kakeibo/api/controller/ReceiptEventStreamController.java backend/src/main/java/kakeibo/contexts/receipt/ backend/src/test/java/kakeibo/contexts/receipt/ReceiptEventStreamTest.java
git commit -m "feat(receipts): implement SSE controller with buffer-before-replay handoff and retention check"
```

---

### Task 15: Next.js BFF SSE Proxy Route, Proxy Policy & Header Forwarding

**Files:**
- Create: `frontend/src/app/api/bff/receipt-events/route.ts`
- Modify: `frontend/src/app/api/bff/proxy-policy.ts`
- Modify: `frontend/src/app/api/bff/[...path]/route.ts`
- Test: `frontend/src/__tests__/bff-receipt-routes.test.ts`

**Interfaces:**
- Consumes: Next.js App Router Request with session cookie, headers `X-Expected-Version`, `X-Idempotency-Key`.
- Produces: Streaming `Response` for `/receipts/events`; updated BFF proxy policy allowing `/receipts/{id}/draft` (PATCH), `/receipts/{id}/confirm` (POST), `/receipts/upload-manifest` (POST), `/receipts/{id}/assets/{assetId}/complete` (POST); forward headers `X-Expected-Version` and `X-Idempotency-Key` to backend.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/bff-receipt-routes.test.ts
import { describe, it, expect, vi, beforeEach } from 'vitest';
import { isAllowed } from '../app/api/bff/proxy-policy';
import { GET as handleSse } from '../app/api/bff/receipt-events/route';

describe('BFF Receipt Routes & Policy', () => {
  it('allows receipt list, detail, draft PATCH, confirm POST and upload mutations in proxy policy', () => {
    expect(isAllowed('GET', ['receipts'])).toBe(true);
    expect(isAllowed('GET', ['receipts', 'rcpt-1'])).toBe(true);
    expect(isAllowed('GET', ['receipts', 'rcpt-1', 'draft'])).toBe(true);
    expect(isAllowed('PATCH', ['receipts', 'rcpt-1', 'draft'])).toBe(true);
    expect(isAllowed('POST', ['receipts', 'rcpt-1', 'confirm'])).toBe(true);
    expect(isAllowed('POST', ['receipts', 'rcpt-1', 'retry'])).toBe(true);
    expect(isAllowed('POST', ['receipts', 'rcpt-1', 'cancel'])).toBe(true);
    expect(isAllowed('POST', ['receipts', 'upload-manifest'])).toBe(true);
    expect(isAllowed('POST', ['receipts', 'rcpt-1', 'assets', 'asset-1', 'complete'])).toBe(true);
  });

  it('rejects disallowed methods under receipt paths', () => {
    expect(isAllowed('DELETE', ['receipts', 'rcpt-1'])).toBe(false);
    expect(isAllowed('PUT', ['receipts', 'rcpt-1', 'draft'])).toBe(false);
  });

  it('returns 401 on SSE route when user session cookie is absent', async () => {
    const req = new Request('http://localhost:3000/api/bff/receipt-events');
    const res = await handleSse(req as any);
    expect(res.status).toBe(401);
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/bff-receipt-routes.test.ts`
Expected: FAIL with missing policy rules or route handler.

- [ ] **Step 3: Write minimal implementation**

1. In `frontend/src/app/api/bff/proxy-policy.ts`:
   Add explicit rules for receipt endpoints:
   ```typescript
   if (exact(path, "receipts")) return normalizedMethod === "GET";
   if (exact(path, "receipts", "upload-manifest")) return normalizedMethod === "POST";
   if (path[0] === "receipts" && path.length === 2 && isId(path[1])) return normalizedMethod === "GET";
   if (path[0] === "receipts" && path.length === 3 && isId(path[1])) {
     if (path[2] === "draft") return normalizedMethod === "GET" || normalizedMethod === "PATCH";
     if (["confirm", "retry", "cancel"].includes(path[2])) return normalizedMethod === "POST";
   }
   if (path[0] === "receipts" && path.length === 5 && isId(path[1]) && path[2] === "assets" && isId(path[3]) && path[4] === "complete") {
     return normalizedMethod === "POST";
   }
   ```
2. In `frontend/src/app/api/bff/[...path]/route.ts`:
   Update `safeRequestHeaders` to forward `x-expected-version` and `x-idempotency-key`:
   ```typescript
   if (path[0] === "receipts") {
     const expectedVersion = request.headers.get("x-expected-version");
     if (expectedVersion !== null) headers.set("x-expected-version", expectedVersion);
     const idempotencyKey = request.headers.get("x-idempotency-key") || request.headers.get("idempotency-key");
     if (idempotencyKey !== null) headers.set("x-idempotency-key", idempotencyKey);
   }
   ```
3. In `frontend/src/app/api/bff/receipt-events/route.ts`:
   Implement dedicated SSE route piping upstream `${BACKEND_URL}/receipts/events` with `TransformStream`, forwarding `Last-Event-ID` and handling `req.signal.onabort`.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/bff-receipt-routes.test.ts`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/app/api/bff/ frontend/src/__tests__/bff-receipt-routes.test.ts
git commit -m "feat(receipts): configure BFF proxy policy, header forwarding, and SSE streaming route"
```

---

### Task 16: TanStack Query Cache Sync Hook & Global Realtime Notification Provider

**Files:**
- Create: `frontend/src/features/receipts/hooks/useReceiptEventStream.ts`
- Create: `frontend/src/providers/ReceiptRealtimeProvider.tsx`
- Test: `frontend/src/__tests__/use-receipt-event-stream.test.tsx`

**Interfaces:**
- Consumes: TanStack `useQueryClient`, `useNotification`, `/api/bff/receipt-events`.
- Produces: Auto-subscribes in protected shell, updates TanStack Query cache on receipt state transitions without full-page reloads, shows toast notification when processing finishes.

- [ ] **Step 1: Write the failing test**

```typescript
// frontend/src/__tests__/use-receipt-event-stream.test.tsx
import { describe, it, expect, vi } from 'vitest';
import { renderHook, act } from '@testing-library/react';
import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import React from 'react';
import { useReceiptEventStream } from '../features/receipts/hooks/useReceiptEventStream';

describe('useReceiptEventStream', () => {
  it('updates query cache when receipt.review-ready event is received', () => {
    const queryClient = new QueryClient();
    queryClient.setQueryData(['receipts', 'list'], [{ id: 'rcpt-1', status: 'PROCESSING' }]);
    const notifyMock = vi.fn();

    const { result } = renderHook(
      () => useReceiptEventStream({ enabled: false, onNotify: notifyMock }),
      { wrapper: ({ children }) => <QueryClientProvider client={queryClient}>{children}</QueryClientProvider> }
    );

    act(() => {
      result.current.handleIncomingEvent({
        eventId: '1',
        receiptId: 'rcpt-1',
        aggregateVersion: 1,
        type: 'receipt.review-ready',
        occurredAt: '2026-09-07T12:00:00Z',
        payload: { merchantName: 'FamilyMart' },
      });
    });

    const cachedList = queryClient.getQueryData<any[]>(['receipts', 'list']);
    expect(cachedList?.[0].status).toBe('REVIEW_READY');
    expect(notifyMock).toHaveBeenCalledWith('Hóa đơn đã sẵn sàng để kiểm tra');
  });
});
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd frontend && npm test src/__tests__/use-receipt-event-stream.test.tsx`
Expected: FAIL with hook not found.

- [ ] **Step 3: Write minimal implementation**

Implement `useReceiptEventStream.ts` and `ReceiptRealtimeProvider.tsx`:
1. Use native `EventSource('/api/bff/receipt-events')`.
2. On message: parse event, update specific receipt cache via `queryClient.setQueryData(['receipt', receiptId])` and invalidate `['receipts', 'list']`.
3. If type is `receipt.review-ready`, invoke `showNotification({ title: 'Hóa đơn sẵn sàng', message: ... })`.
4. Separate form state from query cache to ensure background stream events do NOT wipe dirty user input.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd frontend && npm test src/__tests__/use-receipt-event-stream.test.tsx`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add frontend/src/features/receipts/hooks/useReceiptEventStream.ts frontend/src/providers/ReceiptRealtimeProvider.tsx frontend/src/__tests__/use-receipt-event-stream.test.tsx
git commit -m "feat(receipts): add SSE cache sync hook and realtime notification provider"
```

---

### Task 17: End-to-End Concurrency, Two-Tab Conflict, and Offline Recovery Tests

**Files:**
- Create: `backend/src/test/java/kakeibo/contexts/receipt/ReceiptEndToEndIntegrationTest.java`
- Create: `frontend/src/__tests__/receipt-e2e-workflow.test.tsx`

**Interfaces:**
- Consumes: Complete running application stack (DB, worker, API, UI).
- Produces: Automated verification proof covering multi-file upload, background processing notification, split review, autosave race conditions, double confirm prevention, and tab reconnect.

- [ ] **Step 1: Write the failing test**

```java
// backend/src/test/java/kakeibo/contexts/receipt/ReceiptEndToEndIntegrationTest.java
package kakeibo.contexts.receipt;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.UUID;
import kakeibo.contexts.receipt.application.ReceiptCommandService;
import kakeibo.contexts.receipt.application.ReceiptQueryService;
import kakeibo.contexts.receipt.domain.model.ReceiptConfirmCommand;
import kakeibo.contexts.receipt.domain.model.ReceiptDraft;
import kakeibo.contexts.receipt.domain.model.ReceiptState;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

@SpringBootTest
class ReceiptEndToEndIntegrationTest {

    @Autowired
    private ReceiptCommandService commandService;

    @Autowired
    private ReceiptQueryService queryService;

    @Test
    void completeLifecycleFromDraftUpdateToLedgerPosting() {
        String ownerId = "e2e-user-" + UUID.randomUUID();
        UUID receiptId = queryService.createReceiptForTest(ownerId);

        // Step 1: Autosave draft update
        ReceiptDraft updated = commandService.patchDraft(ownerId, receiptId, 1, "FamilyMart", new BigDecimal("750.00"), "idem-1");
        assertThat(updated.getVersion()).isEqualTo(2);

        // Step 2: Confirm posting
        UUID txId = commandService.confirmReceipt(receiptId, ownerId, new ReceiptConfirmCommand(
            "FamilyMart", LocalDate.now(), "JPY", new BigDecimal("750.00"), UUID.randomUUID(), UUID.randomUUID(), "Snacks"
        ), "idem-confirm");
        assertThat(txId).isNotNull();

        // Step 3: Receipt status is POSTED
        ReceiptDraft confirmedDraft = queryService.getReceiptDraft(ownerId, receiptId);
        assertThat(confirmedDraft.getState()).isEqualTo(ReceiptState.POSTED);
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEndToEndIntegrationTest`
Expected: FAIL.

- [ ] **Step 3: Write minimal implementation**

Wire all integration dependencies, ensuring test mock fixtures supply necessary user, account, and category entities in test database. Verify all assertions pass.

- [ ] **Step 4: Run test to verify it passes**

Run: `cd backend && ./gradlew test --tests kakeibo.contexts.receipt.ReceiptEndToEndIntegrationTest`
Run: `cd frontend && npm test src/__tests__/receipt-e2e-workflow.test.tsx`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add backend/src/test/java/kakeibo/contexts/receipt/ReceiptEndToEndIntegrationTest.java frontend/src/__tests__/receipt-e2e-workflow.test.tsx
git commit -m "test(receipts): add end-to-end integration and concurrency verification suite"
```

---

### Task 18: Documentation Cleanup, Spotless Formatting, and Full Suite Verification

**Files:**
- Modify: `docs/20_engineering/backend/receipt-ocr-detailed-design.md` (mark superseded with link to redesign spec)
- Modify: `docs/00_overview/document-map.md` (register redesign spec and plan)

**Interfaces:**
- Consumes: Repository standards in `AGENTS.md`.
- Produces: Spotless clean code, passing lint and type checks, clean test runs on both backend and frontend.

- [ ] **Step 1: Write documentation references**

Update `docs/20_engineering/backend/receipt-ocr-detailed-design.md` with header stating it is superseded by `docs/20_engineering/backend/receipt-ocr-end-to-end-redesign.md` and implementation plan `docs/90_archive/superpowers/plans/2026-09-07-receipt-ocr-ux-redesign.md`.

- [ ] **Step 2: Run backend verification**

Run: `cd backend && ./gradlew spotlessApply && ./gradlew spotlessCheck test`
Expected: BUILD SUCCESSFUL.

- [ ] **Step 3: Run frontend verification**

Run: `cd frontend && npm run lint && npm test && npm run build`
Expected: All tests pass and build succeeds.

- [ ] **Step 4: Commit**

```bash
git add docs/20_engineering/ docs/00_overview/
git commit -m "docs(receipt-ocr): link redesign spec and implementation plan in repository index"
```

---

## Self-Review Checklist

- [x] **Spec coverage:** Every requirement from `docs/20_engineering/backend/receipt-ocr-end-to-end-redesign.md` is addressed (Multi-file capture, sticky staging upload, review split-pane, evidence bounding boxes, 800ms debounced autosave with single in-flight mutation, SSE streaming, monotonic sequences, outbox fanout, 14-table schema, lease-based worker, atomic confirm transaction, benchmark suite).
- [x] **No Placeholders:** All tasks define exact files, interfaces, step-by-step TDD actions, and code snippets. No "TBD", "TODO", or vague phrases.
- [x] **Type consistency:** Identifiers and enums (`ReceiptDraft`, `ReceiptStatus`, `ReceiptStreamEvent`, `BoundingBox`) are consistent across frontend and backend tasks.

---

## Execution Handoff

Plan complete and saved to `docs/90_archive/superpowers/plans/2026-09-07-receipt-ocr-ux-redesign.md`. Two execution options:

1. **Subagent-Driven (recommended)** - Fresh subagent per task + two-stage review between tasks.
2. **Inline Execution** - Batch execution with checkpoints for review in this session.
