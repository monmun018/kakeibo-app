# Frontend Feature Boundaries Refactor Design

## Bối cảnh

Parent issue #34 yêu cầu chuyển frontend từ page-centric sang feature ownership mà không thay đổi UX hoặc backend API. Hiện tại nhiều App Router page đang đồng thời sở hữu transport, API DTO, response fallback, server state, form/modal state và rendering. Các ví dụ lớn nhất là Calendar, Transactions, Categories, Accounts và Budgets.

Frontend đã có một phần cấu trúc feature-first cho Analytics, PDF Import và Mail Import, nhưng mỗi vùng vẫn tự triển khai request parsing và error handling. `Account`, `Category`, `PageResponse` và các fallback dạng `array | items | data` cũng đang lặp lại dù backend đã có canonical response contract.

Thiết kế này định nghĩa target architecture và chuỗi delivery cho parent #34 cùng các sub-issue #38 đến #42.

## Mục tiêu

- `app/**/page.tsx` của core screens chỉ còn route/composition responsibilities.
- Business components, API access, DTO, model, mapper và state orchestration thuộc feature sở hữu use case.
- Chỉ có một browser BFF transport cho path validation, headers, parsing và normalized errors.
- Cross-feature dependency đi qua public contract hẹp và có owner rõ ràng.
- Refactor được chia thành các PR tuần tự, luôn có trạng thái parent branch reviewable và có thể kiểm thử.
- Existing UX, notification policy, data-table policy, BFF security và backend API contract được giữ nguyên.

## Ngoài phạm vi

- Redesign UI/UX hoặc navigation.
- Thay đổi backend endpoint hoặc response contract.
- Thêm Redux, React Query hoặc global server-state cache.
- Thêm runtime schema validation cho mọi response.
- Tạo generic repository, generic form framework hoặc folder scaffold đồng loạt.
- Gom PDF Import và Mail Import vào một feature chung chỉ vì cùng có chữ import.

## Hướng tiếp cận được chọn

Refactor dùng parent integration branch và child PR tuần tự. Cách này giữ toàn bộ chương trình refactor tách khỏi `master`, nhưng mỗi sub-issue vẫn có diff, review và acceptance gate riêng.

Stacked PR chưa merge và big-bang PR bị loại vì làm dependency/review state khó xác định, đồng thời không đáp ứng yêu cầu self-check từng sub-issue trước khi tích hợp.

## Branch và PR topology

```text
master
└── refactor/frontend-feature-boundaries          # parent #34
    ├── #38 refactor/frontend-bff-foundation
    ├── #39 refactor/frontend-ledger-features
    ├── #40 refactor/frontend-calendar-budgets
    ├── #41 refactor/frontend-receipt-pdf-import
    └── #42 refactor/frontend-boundary-cleanup
         ↓ parent integration verification
    Parent PR #34 → master
```

Quy trình bắt buộc:

1. Parent branch được tạo từ `origin/master` mới nhất và giữ mở dưới dạng draft PR target `master`.
2. Branch #38 được tạo từ parent branch; child PR target parent branch.
3. Codex review actual diff và chạy verification độc lập trước khi child PR được merge.
4. Chỉ sau khi child PR merge và parent branch xanh mới tạo branch cho issue kế tiếp.
5. Parent branch chỉ nhận reviewed child PR hoặc focused integration-fix PR; không nhận production code trực tiếp.
6. Child PR được squash merge để mỗi sub-issue tạo một commit rõ ràng trên parent.
7. Parent PR dùng merge commit vào `master` để giữ lịch sử các sub-issue đã review.

Không rewrite parent history sau khi đã có child PR phụ thuộc. Khi `master` có thay đổi liên quan trong thời gian refactor, merge `master` vào parent tại một integration checkpoint và chạy lại full gates trước khi tiếp tục.

## Target source architecture

```text
frontend/src
├── app                         # routes, layouts, metadata, route handlers
├── features
│   ├── accounts
│   ├── categories
│   ├── transactions
│   ├── budgets
│   ├── calendar
│   ├── import-pdf
│   ├── receipt-ocr
│   ├── analytics
│   └── mail-import
├── components
│   ├── ui                      # reusable presentation primitives
│   └── ...                     # app shell, providers, global navigation
├── auth                        # browser/server session infrastructure
├── backend                     # server-only backend client
├── hooks                       # technical UI hooks
├── i18n
└── lib                         # technical utilities without business ownership
```

Feature không bắt buộc có đủ `api/components/hooks/model`. Chỉ tạo file hoặc folder khi complexity thực tế cần. Một feature nhỏ có thể chỉ có `api.ts`, model, screen và `index.ts`.

## Ownership map

| Feature | Sở hữu | Public contract có chủ đích |
|---|---|---|
| Accounts | Account API, model và management screen | `AccountOption`, account option query |
| Categories | Category API, model và management screen | `CategoryOption`, category option query |
| Transactions | List/editor/filter, transaction API, form/command model | Transaction entry fields và commands cần cho Calendar |
| Calendar | Report DTO/model, calendar state, day cells và day detail | Screen-level entrypoint |
| Budgets | Budget API/model/editor | Screen-level entrypoint |
| PDF Import | Preview, commit, history và wizard state | Route screens của PDF workflow |
| Receipt OCR | Upload, polling, review, preview và confirm | Route screens của receipt workflow |
| Analytics | Dashboard composition và dashboard-specific model | Dashboard screen |
| Mail Import | Generic mail-import workflow; provider là lựa chọn nội bộ | Mail-import screens và provider-neutral models |

Business components hiện ở root được chuyển về owner:

- `components/calendar/*` sang `features/calendar/components/*`.
- `transaction-form-fields.tsx`, transaction filter và secondary navigation sang `features/transactions/*`.
- `components/ui` chỉ giữ presentation primitives như button, surface, page header, badge, empty/error/loading state và finance rows/progress primitives.

App shell, providers, theme, protected shell và global navigation được phép ở root `components` vì đây là application composition, không phải business feature.

## Public feature boundaries

Mỗi feature có `index.ts` làm public entrypoint. Cross-feature consumers chỉ import từ entrypoint này; deep import vào `api.ts`, internal hook, DTO hoặc mapper bị cấm.

Public contract dùng model hẹp theo semantics của consumer, ví dụ `AccountOption` và `CategoryOption`. Backend DTO không được export mặc định. `index.ts` là public API có chủ đích, không phải deprecated compatibility bridge.

Dependency chính:

```text
Calendar    → Accounts + Categories + Transactions public APIs
Budgets     → Categories public API
PDF Import  → Accounts + Categories public APIs
Receipt OCR → Accounts + Categories public APIs
Mail Import → Accounts + Categories public APIs
Analytics   → public read APIs khi dùng cùng business semantics
```

Nếu Analytics cần dashboard-specific shape, mapper thuộc Analytics; không nâng DTO backend thành shared type chỉ để tránh một type nhỏ có semantics khác.

## Thin route và state separation

Core `page.tsx` chỉ được:

- đọc route params/search params;
- khai báo metadata hoặc server composition phù hợp;
- render feature screen;
- truyền route input đã typed.

Luồng chuẩn:

```text
page.tsx
  → FeatureScreen
    → controller hook hoặc local state
      → feature API
        → shared bffRequest
```

Feature screen có thể giữ local state trực tiếp khi đủ nhỏ. Chỉ tách controller hook, reducer, editor hoặc modal state khi việc tách tạo boundary dễ hiểu và test độc lập hơn. Refactor không chuyển state sang global store.

Presentation components nhận typed props và callback; chúng không biết endpoint, transport DTO hoặc response parsing.

## Shared BFF transport

#38 tạo `bffRequest<T>()` làm browser transport duy nhất trên URL-safety/session behavior hiện có của `bffFetch`.

Contract hỗ trợ:

- relative BFF paths được prefix thành `/api/bff/**`;
- same-origin URL validation, credentials và `Accept-Language`;
- JSON body qua một option có typed intent;
- `FormData` mà không tự đặt multipart `Content-Type`;
- response type `json`, `text`, `blob` và empty response;
- `AbortSignal` cho request lifecycle;
- normalized errors không phụ thuộc i18n.

`bffRequest` đọc response body đúng một lần. JSON là mặc định; `204`, `205` hoặc empty body trả `undefined`. Successful JSON response không parse được tạo `INVALID_RESPONSE` thay vì silently trả text hoặc `null`.

Feature API chịu trách nhiệm dùng `URLSearchParams`, encode path identifiers và chọn response type. Screen, hook và component không gọi `bffRequest` hoặc `bffFetch` trực tiếp.

`bffFetch` giữ same-origin path guard và single redirect guard cho `401`, nhưng sau #42 chỉ là low-level implementation detail của transport. Direct `fetch` trong Next route handlers, server-only backend client và `/api/auth/**` session routes nằm ngoài browser BFF transport rule.

## Canonical response và mapping

Frontend dùng backend contract hiện tại làm nguồn sự thật:

- `/accounts`, `/categories` và `/budgets` trả array.
- `/transactions` trả page `{ items, page, size, total }`.
- Calendar/report, Receipt, PDF Import và Mail Import dùng response records riêng của endpoint.

Không giữ union fallback `array | items | data`. Feature API nhận canonical DTO, mapper chuyển sang feature model, rồi controller cập nhật state:

```text
Backend DTO → feature API → mapper → feature model → state → presentation
Form model → command mapper → feature API → backend command DTO
```

Mapper chỉ xử lý khác biệt có ý nghĩa như enum casing, date representation, amount semantics hoặc view model. Mapper không che giấu contract drift.

## Error handling

`bffRequest` ném normalized error không phụ thuộc translation với các trường:

- HTTP `status` nếu có;
- stable `code`;
- optional `serverMessage`;
- structured `details`;
- field violations.

Luật xử lý:

- Network failure thành `NETWORK_ERROR`.
- Successful response không đúng declared format thành `INVALID_RESPONSE`.
- `4xx/5xx` được parse từ stable backend error contract.
- `AbortError` được giữ riêng; controller bỏ qua cancellation do unmount hoặc query replacement.
- `401` tiếp tục session-expired redirect một lần.

Translation xảy ra tại controller/presentation boundary qua shared error presenter. Feature API không nhận hàm `t`.

Presentation giữ policy hiện tại:

- transient success/info dùng `NotificationProvider`;
- field validation gắn với form field;
- section-scoped load/save hoặc persistent recovery dùng inline state;
- không tin mutable server wording khi đã có stable error code.

Receipt preview content dùng `responseType: blob`; PDF/receipt upload dùng `FormData`. Không tạo request helper riêng cho file workflows.

## Legacy allowlist và architecture enforcement

#38 thêm source-boundary test với explicit legacy allowlist. Initial production allowlist từ parent branch gồm:

- `app/(protected)/accounts/page.tsx`
- `app/(protected)/budgets/page.tsx`
- `app/(protected)/calendar/page.tsx`
- `app/(protected)/categories/page.tsx`
- `app/(protected)/profile/page.tsx`
- `app/(protected)/settings/page.tsx`
- `app/(protected)/tools/import-pdf/history/[fileId]/page.tsx`
- `app/(protected)/tools/import-pdf/history/page.tsx`
- `app/(protected)/tools/receipt-ocr/api.ts`
- `app/(protected)/transactions/new/page.tsx`
- `app/(protected)/transactions/page.tsx`
- `features/analytics/components/DashboardClient.tsx`
- `features/import-pdf/PdfImportFlow.tsx`
- `features/mail-import/api.ts`

Không được thêm legacy entry mới. Mỗi migration PR phải xóa entry thuộc scope của nó. #42 chỉ hoàn thành khi allowlist bằng zero.

Architecture tests kiểm tra:

- core pages không gọi `fetch`, `bffFetch` hoặc `bffRequest`;
- screen/component/hook không gọi shared transport trực tiếp;
- chỉ feature API modules import `bffRequest`;
- `components/ui` không import business feature;
- `lib` không import `features`;
- cross-feature imports đi qua feature public entrypoint;
- không còn business component ở root `components`.

Acceptance “một BFF implementation duy nhất” áp dụng cho parent #34. Gate của #38 là canonical transport tồn tại, code mới không tạo duplication và legacy inventory bị khóa giảm dần.

## Sub-issue delivery plan

### #38 — Shared transport và conventions

- Tạo `bffRequest`, normalized error contract và focused transport tests.
- Viết source-boundary tests và initial legacy allowlist.
- Ghi convention feature ownership, public imports và thin routes trong canonical frontend docs.
- Không migration core screen trong PR này.

### #39 — Transactions, Accounts và Categories

- Tạo feature ownership cho ba feature.
- Di chuyển pages thành thin route wrappers.
- Di chuyển transaction editor/filter/form fields về Transactions.
- Xuất Account/Category option contracts và transaction entry contract cần cho feature sau.
- Xóa local helpers, fallback DTO và allowlist entries thuộc scope.

### #40 — Calendar và Budgets

- Di chuyển Calendar components, report models, filters và orchestration về Calendar.
- Di chuyển Budget API/model/editor về Budgets.
- Dùng public contracts từ #39, không deep import.
- Giữ Calendar selection, keyboard, double-click add, drag/drop, day detail và responsive cell contract.
- Xóa allowlist entries thuộc scope.

### #41 — Receipt OCR và PDF Import

- Di chuyển Receipt API/screens/components khỏi App Router ownership.
- Hoàn tất feature ownership cho PDF wizard và history routes.
- Dùng shared transport cho JSON, FormData và blob.
- Giữ upload, polling, preview, retry, review, confirm, PDF preview/commit/history và notification behavior.
- Xóa allowlist entries thuộc scope.

### #42 — Cleanup và final boundary audit

- Chuyển Analytics, Mail Import, Profile và Settings sang canonical transport boundary trong phạm vi cần để xóa helper duplication.
- Xóa `localizedBffFetch`, local request/parser, fallback response shapes và deprecated import bridges.
- Đưa legacy allowlist về zero.
- Chạy final architecture audit và cập nhật docs theo source tree thực tế.

## Antigravity Worker orchestration

Antigravity được dùng cho production implementation sau khi design và implementation plan của từng bounded objective đã được chốt. Codex giữ vai trò architect, orchestrator, reviewer và deterministic verifier.

Mỗi child issue có dedicated disposable worktree từ parent branch mới nhất. Issue lớn có thể chia thành nhiều worker objectives nhỏ, chạy tuần tự trong cùng child branch. Một objective phải có:

- một mục tiêu cụ thể;
- prohibited changes;
- deterministic acceptance criteria;
- focused verification commands;
- stopping point rõ ràng.

Codex không ghi vào worktree khi worker đang chạy. Sau worker result, Codex kiểm tra Git status và actual diff, rồi tự chạy verification. Worker `succeeded` không phải completion evidence.

Với defect cụ thể, Codex có thể gửi bounded fix request chứa finding và verification command; tối đa hai lần cho cùng defect class. Architectural ambiguity, unsafe change, environment failure hoặc repeated failure phải dừng delegation và quay lại workflow gate.

## Testing strategy

### Transport tests

- JSON success và empty response.
- Flat/nested API error payload.
- Network failure và invalid successful JSON.
- `401` redirect guard.
- `AbortError` behavior.
- JSON headers, `FormData` multipart behavior, blob/text response.
- Same-origin/path safety được giữ nguyên.

### Feature tests

- API DTO-to-model mapper dùng canonical response.
- Loading, empty, failure và mutation state.
- Form validation và stable error presentation.
- Existing notification behavior.
- Feature-specific interaction contracts.

### Architecture tests

- Thin route source contract.
- Transport import rules.
- Cross-feature public entrypoint rules.
- Legacy allowlist chỉ giảm, không tăng.
- `components/ui` và `lib` không nhận business ownership.

### Child PR gates

Mỗi child PR chạy:

```bash
cd frontend
npm test -- <focused-test-files>
npm run lint
npm test
npm run build
git diff --check
```

Sau `next build`, kiểm tra Git status và không stage generated `next-env.d.ts` nếu thay đổi đó không có chủ đích.

PR description phải ghi parent base SHA, issue scope, removed allowlist entries, focused/full commands và kết quả. Child PR chỉ merge khi actual diff đã được review, parent branch không bị behind và mọi gate trong scope pass.

## Rollback và integration repair

- Regression phát hiện trước child merge được sửa trong child branch.
- Regression phát hiện sau child merge được xử lý bằng focused fix PR target parent hoặc revert child commit trên parent.
- Không bắt đầu issue kế tiếp khi parent chưa xanh trở lại.
- Không reset hoặc rewrite parent history đã chia sẻ.
- Integration failure sau #42 được sửa bằng focused integration PR target parent trước parent final review.

## Parent #34 final acceptance

Sau khi #42 merge:

1. Review toàn bộ diff `master...refactor/frontend-feature-boundaries`.
2. Legacy allowlist bằng zero.
3. Core pages là thin route boundaries.
4. Không còn duplicated browser BFF request/parser hoặc common response fallback.
5. Business components và types có owner rõ ràng.
6. Cross-feature imports đi qua public contracts.
7. `npm run lint`, full `npm test`, `npm run build` và `git diff --check` pass.
8. Manual smoke Transactions, Accounts, Categories, Budgets, Calendar, PDF Import, Receipt OCR, Dashboard và Mail Import pass.
9. Canonical frontend source-organization docs phản ánh source tree thực tế.
10. Existing UX, backend API, notification và consumer-finance presentation policies không đổi.

Chỉ sau các gate này parent PR mới được chuyển khỏi draft và merge vào `master`.

## Baseline precondition

Parent branch được tạo từ `origin/master` tại commit `5cd5414b`. Baseline frontend hiện có một failure ngoài scope refactor: `auth-source-audit.test.ts` vẫn trỏ đến package path Refresh Token cũ sau backend package migration. Kết quả baseline là 470 pass, 1 fail, 7 skip.

Trước khi bắt đầu implementation #38, lỗi baseline này phải được sửa bằng một focused prerequisite change và parent branch phải nhận bản `master` đã xanh. Không gộp silently lỗi baseline vào acceptance của #38 và không tuyên bố refactor test-green khi failure này còn tồn tại.
