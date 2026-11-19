# Quy Tắc Entry Point, Boundary, BFF Và Kiểm Thử Frontend

## Mục đích

- Bảo đảm mọi miền chức năng dưới `frontend/src/features/<feature>/` chỉ giao tiếp với bên ngoài qua public barrel `index.ts`.
- Giữ ranh giới rõ ràng giữa thin App Router routes (`app/`), miền chức năng (`features/`), presentation primitives (`components/ui/`) và technical utilities (`lib/`).
- Chuẩn hóa bộ lệnh kiểm tra tĩnh, format, test và build trước khi mở PR.

## Quy tắc Entry Point, Boundary và BFF

- **Feature barrel (`index.ts`)**: Mọi feature dưới `frontend/src/features/<feature>/` phải khai báo hợp đồng công khai tại `features/<feature>/index.ts`. Toàn bộ code bên ngoài feature đó (gồm `app/`, `components/`, `providers/` và các feature khác) chỉ được import qua `features/<feature>`, **cấm** deep import vào file nội bộ (`api.ts`, `components/*`, `hooks/*`, `*-helpers.ts`).
- **Thin App Router routes (`app/`)**: `page.tsx` và `layout.tsx` chỉ đọc params/searchParams, khai báo metadata, làm server composition khi cần và render `*Screen`.
- **Luồng dữ liệu BFF duy nhất**: `page -> screen -> controller/local state -> feature API -> bffRequest -> bffFetch`. Không gọi trực tiếp `bffRequest`, `bffFetch` hoặc `/api/bff/*` từ component/screen ngoài module API của feature.
- **Tài liệu thiết kế & ranh giới chi tiết**: xem [Frontend & BFF](../../../knowledge/architecture/frontend-and-bff.md).
- **Orval OpenAPI client**: Khi contract OpenAPI backend thay đổi, chạy `npm run api:generate` (kiểm tra diff bằng `npm run api:generate:check`); không gọi trực tiếp generated client từ server component hoặc bỏ qua `bffRequest` (xem [Frontend & BFF — OpenAPI & Orval](../../../knowledge/architecture/frontend-and-bff.md)).
- **Shared UI & i18n**: Tuân thủ [Thành phần UI dùng chung và đa ngôn ngữ (i18n)](shared-ui-and-i18n-policy.md).

## Quy tắc Kiểm Thử & Static Analysis

Chạy các lệnh sau từ thư mục `frontend/`:

- `npm run typecheck`: Chạy `next typegen && tsc --noEmit` để kiểm tra toàn bộ kiểu TypeScript và typed routes.
- `npm run lint`: Chạy `eslint .` theo cấu hình ESLint 9 flat config tại `frontend/eslint.config.mjs`. Yêu cầu 0 error.
- `npx prettier --check <changed-files>` (hoặc `npm run format:check` / `npm run format` theo cấu hình `frontend/.prettierrc`): Các file mới tạo hoặc được chỉnh sửa phải đạt format Prettier chuẩn (mã nguồn cũ chưa được format toàn bộ).
- `npm test`: Chạy toàn bộ test suite Vitest (`vitest run`), bao gồm các guardrail tests:
  - `src/__tests__/frontend-source-boundaries.test.ts` (feature barrels, `bffRequest`, `components/ui` & `lib` isolation, no Recharts on transaction routes)
  - `src/__tests__/i18n-translations.test.ts` (đối ứng đầy đủ key trên 3 ngôn ngữ `en` / `ja` / `vi`)
  - `src/__tests__/shared-ui-adoption.test.ts` (dùng canonical UI primitives)
  - `src/__tests__/auth-source-audit.test.ts` (ranh giới bảo mật auth BFF)
- `npm run build`: Xác nhận bản build production Next.js hoàn chỉnh.

## Checklist trước khi mở PR

- [ ] `npm run typecheck` pass.
- [ ] `npm run lint` pass với 0 error.
- [ ] Các file frontend thay đổi đạt `npx prettier --check <changed-files>`.
- [ ] `npm test` pass (bao gồm `frontend-source-boundaries.test.ts`, `i18n-translations.test.ts`, `shared-ui-adoption.test.ts`, `auth-source-audit.test.ts`).
- [ ] `npm run build` pass.
- [ ] Nếu thay đổi API backend, đã chạy `npm run api:generate:check` (hoặc giải thích lý do chưa cập nhật).
- [ ] Các màn hình/component lớn đã được tách hợp lý theo trách nhiệm (`components/`, `hooks/`, `*-helpers.ts`), không lộ internal files ra ngoài feature barrel.
