# Quy Tắc Tổ Chức Source Frontend và Boundary Feature

## 1. Mục đích và phạm vi

- Document này định nghĩa quy chuẩn kiến trúc frontend, phân định quyền sở hữu (ownership), ranh giới giữa App Router pages (`app/`), miền chức năng (`features/`), thành phần UI dùng chung (`components/ui`), và tiện ích kỹ thuật (`lib/`).
- Quy định áp dụng cho toàn bộ mã nguồn frontend dưới `frontend/src`, thuộc chương trình tái cấu trúc từ page-centric sang feature ownership (parent issue #34, sub-issues #38 - #42).
- Giữ nguyên toàn bộ trải nghiệm người dùng (UX), chính sách thông báo, chính sách data table, và backend API contracts hiện tại.

## 2. Cấu trúc cây thư mục mục tiêu (Target Source Tree)

Target architecture chuẩn cho `frontend/src`:

```text
frontend/src
├── app                         # routes, layouts, metadata, route handlers, composition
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
├── i18n                        # localization dictionaries and providers
└── lib                         # technical utilities without business ownership
```

Trách nhiệm chi tiết theo thư mục:
- **`app/`**: Nơi định nghĩa các tuyến đường App Router (Next.js), layout, metadata, params/searchParams parsing, và server-side composition. Các file trang ở đây chỉ đóng vai trò thin routes.
- **`features/`**: Nơi chứa toàn bộ logic nghiệp vụ theo từng miền chức năng (use case ownership). Mỗi feature quản lý API, DTO, mapper, model, screen và business components của miền đó. Không bắt buộc mọi feature phải có đủ các subfolder/file; chỉ tạo khi thực sự có nhu cầu phức tạp.
- **`components/ui`**: Thư viện chứa các thành phần hiển thị dùng chung (presentation primitives như Button, Surface, PageHeader, Badge, Input, Table primitives). Thuần túy phục vụ hiển thị, không chứa business ownership.
- **`components/` (root)**: Chứa các thành phần composition cấp ứng dụng như app shell, `NotificationProvider`, theme provider, protected shell, và navigation toàn cục.
- **`auth/`**: Hạ tầng quản lý phiên đăng nhập/đăng xuất phía browser và server (cookies, Redis session, auth handlers).
- **`backend/`**: Client giao tiếp trực tiếp từ server-side Next.js tới Spring Boot (server-only).
- **`hooks/`**: Custom hooks kỹ thuật thuần túy UI (ví dụ `useTheme`, `useNotification`), không chứa logic nghiệp vụ tài chính.
- **`i18n/`**: Từ điển dịch thuật đa ngôn ngữ và i18n providers.
- **`lib/`**: Các tiện ích kỹ thuật chia sẻ toàn cục, không sở hữu logic nghiệp vụ (ví dụ `bff-request.ts`, `bff-fetch.ts`, `api-error.ts`).

## 3. Ranh giới tuyến đường (Route Boundary)

Các file `page.tsx` và `layout.tsx` thuộc App Router (`app/`) tuân thủ nghiêm ngặt nguyên tắc thin route:
- Chỉ làm nhiệm vụ đọc route params / search params và parse/validate kiểu dữ liệu đầu vào.
- Khai báo page metadata, static/dynamic configuration.
- Thực hiện server orchestration / composition nếu có.
- Render màn hình feature tương ứng (`FeatureScreen`) và truyền props đã được typed đầy đủ.
- **Luồng kết nối**: Ví dụ `app/(protected)/transactions/page.tsx` chỉ chuyển tiếp tham số và render `TransactionFeatureScreen`. Mọi logic quản lý state, gọi API và xử lý dữ liệu thuộc về màn hình feature.

## 4. Quyền sở hữu của Feature (Feature Ownership)

Mỗi feature đặt tại `features/<feature-name>` sở hữu toàn bộ vòng đời use case của miền đó:
- **API DTO**: Định nghĩa cấu trúc request/response contract trao đổi với BFF.
- **Mapper**: Chuyển đổi dữ liệu giữa backend DTO và frontend feature model (biến đổi enum casing, representations cho date/time, amount semantics, view model).
- **Model**: Kiểu dữ liệu nội bộ được thiết kế tối ưu cho giao diện và state của feature.
- **Screen**: Component cấp màn hình (`*Screen.tsx` hoặc `*FeatureScreen`), đóng vai trò container tiếp nhận route input và điều phối state.
- **Local Orchestration / Controller**: Custom hooks (ví dụ `useTransactionEditor`, `useCalendarState`) hoặc local state để điều phối form, dialog, filters, pagination, UI interactions.
- **Business Components**: Các UI component mang tính chất nghiệp vụ cụ thể của miền (ví dụ transaction filter, account option dropdown, category badge, calendar day cell).

## 5. Giao diện công khai của Feature (Public Feature API)

- Mỗi feature công khai các contracts và components của mình qua duy nhất entrypoint `features/<feature-name>/index.ts`.
- Mọi module bên ngoài (feature khác hoặc App Router pages) chỉ được phép import qua entrypoint public này. Dùng relative import theo vị trí consumer và dừng tại folder feature, ví dụ từ Transactions: `import { AccountOption } from "../accounts";`; không import tiếp vào file nội bộ.
- **Cấm deep import**: Tuyệt đối không import trực tiếp vào các file nội bộ như `features/<feature-name>/api.ts`, internal hooks, DTOs, hay mappers từ ngoài feature.
- **Quyền riêng tư DTO**: Backend DTOs mặc định là private bên trong feature. Chỉ các contract thu hẹp (gần với nhu cầu của consumer) mới được public khi thực sự có nhu cầu dùng cross-feature (ví dụ `AccountOption`, `CategoryOption`). DTO backend không được export mặc định thành shared type.

Dependency chính giữa các feature:
```text
Calendar    → Accounts + Categories + Transactions public APIs
Budgets     → Categories public API
PDF Import  → Accounts + Categories public APIs
Receipt OCR → Accounts + Categories public APIs
Mail Import → Accounts + Categories public APIs
Analytics   → public read APIs khi dùng cùng business semantics
```

## 6. Ranh giới dùng chung (Shared Boundaries: components/ui & lib)

- **`components/ui`**:
  - Chỉ chứa các presentation primitives thuần túy (Button, Surface, PageHeader, Badge, Input, Finance rows/progress primitives).
  - Phải ở trạng thái presentation-only: không import từ `features/`, không chứa endpoint path, không chứa BFF response parsing hay logic nghiệp vụ.
- **`lib/`**:
  - Chỉ chứa các tiện ích kỹ thuật chia sẻ (`bff-request.ts`, `bff-fetch.ts`, `api-error.ts`, date utils, number formatters).
  - Phải ở trạng thái technical-only: không import từ `features/`, không chứa business models hay quy tắc nghiệp vụ kakeibo.

## 7. Luồng dữ liệu qua BFF (BFF Transport Flow)

Luồng thực thi chính xác từ App Router page đến hạ tầng mạng:

```text
page → screen → controller/local state → feature API → bffRequest → bffFetch
```

Chi tiết trách nhiệm từng nấc:
1. **`page`**: Thin boundary tiếp nhận route arguments và render `screen` (ví dụ `app/(protected)/transactions/page.tsx` render `TransactionFeatureScreen`).
2. **`screen`**: Container giao diện chính của feature.
3. **`controller/local state`**: Custom hook hoặc local state quản lý luồng tương tác UI, bắt sự kiện người dùng và gọi feature API.
4. **`feature API`**: Module API của feature (`features/<feature-name>/api.ts`), định nghĩa các phương thức gọi BFF với path, params và payload cụ thể.
5. **`bffRequest`**: High-level typed browser transport duy nhất (`lib/bff-request.ts`). Xử lý prefix `/api/bff/*`, header JSON/FormData, `AbortSignal`, parse JSON/text/blob, và throw `BffRequestError` đã được chuẩn hóa.
6. **`bffFetch`**: Low-level fetch wrapper (`lib/bff-fetch.ts`). Đảm bảo cùng-origin path guard và xử lý single-flight redirect khi nhận mã lỗi `401` (phiên hết hạn).

## 8. Quy tắc lỗi và thông báo (Error & Notification Rules)

- **Mã lỗi transport không phụ thuộc ngôn ngữ (Stable Non-localized Transport Codes)**:
  - `bffRequest` ném về `BffRequestError` chứa mã lỗi ổn định từ server hoặc các mã transport chuẩn hóa: `NETWORK_ERROR`, `INVALID_RESPONSE`, `UNKNOWN`.
  - Transport layer tuyệt đối không nhận hàm dịch `t` và không tự localization văn bản.
  - Việc dịch thuật và chuyển đổi mã lỗi thành văn bản hiển thị diễn ra tại ranh giới controller/presentation thông qua helper `presentApiError(error, t)`.
  - Chuỗi thông điệp nguyên bản từ server (`serverMessage`) không bao giờ được dùng làm văn bản hiển thị trực tiếp cho người dùng cuối khi đã có mã lỗi ổn định.
- **Chính sách Notification (Notification & Feedback Policy)**:
  - Phù hợp với [Policy thông báo và phản hồi](../../40_standards/frontend/notification-policy.md):
  - Phản hồi tạm thời, thông báo thành công (success) và thông tin chung (info) phải sử dụng `NotificationProvider` / `useNotification()`.
  - Cảnh báo inline (inline alerts/errors) chỉ dùng cho: lỗi validation theo từng trường form, lỗi load/save gắn chặt với một vùng màn hình cụ thể, hoặc trạng thái phục hồi/persistent recovery (như nút undo) bám dính vào surface hiện tại.

## 9. Trạng thái chuyển đổi và legacy allowlist (Migration State & Legacy Allowlist)

- Issue #38 thiết lập target architecture, typed transport `bffRequest` và hệ thống guardrail tests. **Issue #38 không tuyên bố các màn hình cốt lõi đã được migrate**.
- Danh sách `LEGACY_TRANSPORT_CONSUMERS` được khóa cứng tại issue #38 nhằm khoanh vùng chính xác các file legacy đang trực tiếp sử dụng `localizedBffFetch` hoặc `bffFetch`:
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
- **Quy tắc allowlist**: Không được phép thêm bất kỳ file sản xuất mới nào vào danh sách này. Các issue tiếp theo (#39 đến #42) sẽ từng bước refactor từng màn hình và xóa bớt phần tử tương ứng. Danh sách allowlist này bắt buộc phải thu hẹp về **0** khi hoàn tất issue #42.

## 10. Lệnh kiểm thử và liên kết tiêu chuẩn (Verification Commands & Policy Links)

- Lệnh kiểm tra ranh giới kiến trúc và allowlist legacy:
  ```bash
  cd frontend
  npm test -- src/__tests__/frontend-source-boundaries.test.ts
  npm run lint
  npm test
  git diff --check
  ```
- Lệnh xác minh nội dung document chuẩn hóa:
  ```bash
  rg -n "app.*FeatureScreen|bffRequest|public|allowlist|components/ui" docs/20_engineering/frontend/source-organization.md
  ```
- Liên kết các policy tiêu chuẩn liên quan:
  - [Thông báo và phản hồi](../../40_standards/frontend/notification-policy.md)
  - [Bảng dữ liệu](../../40_standards/frontend/data-table-policy.md)
  - [Ngôn ngữ thiết kế UI/UX](../../40_standards/frontend/ui-ux-language-policy.md)

## 11. Bối cảnh tích hợp nhánh và PR con (Sequential Integration Context)

Quy trình refactor theo parent issue #34 được chia thành các PR con tuần tự tích hợp vào nhánh parent `refactor/frontend-feature-boundaries`:
1. **#38 (`refactor/frontend-bff-foundation`)**: Tạo `bffRequest`, normalized error parsing, guardrail boundary tests, legacy allowlist và tài liệu kiến trúc này.
2. **#39 (`refactor/frontend-ledger-features`)**: Chuyển đổi Transactions, Accounts và Categories sang feature model & public API.
3. **#40 (`refactor/frontend-calendar-budgets`)**: Chuyển đổi Calendar và Budgets sang feature model & công khai contracts.
4. **#41 (`refactor/frontend-receipt-pdf-import`)**: Chuyển đổi Receipt OCR và PDF Import sang feature model & `bffRequest`.
5. **#42 (`refactor/frontend-boundary-cleanup`)**: Thu dọn Analytics, Mail Import, Profile, Settings, loại bỏ `localizedBffFetch`, đưa legacy allowlist về zero.

Mỗi PR con phải vượt qua các lệnh verification độc lập và được squash merge vào nhánh parent trước khi bắt đầu sub-issue kế tiếp.
