# Quy Tắc Entry Point, Boundary và Kiểm Thử Frontend

## Mục đích

- Bảo đảm mọi miền chức năng dưới `frontend/src/features/<feature>/` chỉ giao tiếp với bên ngoài qua public barrel `index.ts`.
- Tách bạch kiểm tra kiểu tĩnh TypeScript (`typecheck`), kiểm tra quy tắc ESLint (`lint`), kiểm thử Vitest (`test`) và build production (`build`).

## Quy tắc Entry Point của Feature

- Mọi feature đặt dưới `frontend/src/features/<feature>/` phải khai báo hợp đồng công khai tại `features/<feature>/index.ts`.
- Toàn bộ production code bên ngoài `features/<feature>/` (gồm `app/`, `components/`, `providers/`, và các feature khác) chỉ được import qua `features/<feature>` (tự động trỏ tới `index.ts`).
- Cấm import sâu vào file nội bộ như `features/<feature>/api.ts`, `components/*`, `hooks/*`, hoặc `*-helpers.ts` từ bên ngoài feature đó.
- Quy tắc này được kiểm tra tự động trong `frontend/src/__tests__/frontend-source-boundaries.test.ts`.

## Quy tắc Kiểm Thử & Static Analysis

Chạy các lệnh sau từ thư mục `frontend/`:

- `npm run typecheck`: Chạy `next typegen && tsc --noEmit` để kiểm tra toàn bộ kiểu TypeScript và typed routes.
- `npm run lint`: Chạy `eslint .` theo cấu hình ESLint 9 flat config tại `frontend/eslint.config.mjs`. Yêu cầu 0 error.
- `npm test`: Chạy toàn bộ test suite Vitest (`vitest run`).
- `npm run build`: Xác nhận bản build production Next.js hoàn chỉnh.

## Checklist trước khi mở PR

- [ ] `npm run typecheck` pass.
- [ ] `npm run lint` pass với 0 error.
- [ ] `npm test` pass (bao gồm `src/__tests__/frontend-source-boundaries.test.ts`).
- [ ] `npm run build` pass.
- [ ] Các màn hình/component lớn đã được tách hợp lý theo trách nhiệm (`components/`, `hooks/`, `*-helpers.ts`), không lộ internal files ra ngoài feature barrel.
