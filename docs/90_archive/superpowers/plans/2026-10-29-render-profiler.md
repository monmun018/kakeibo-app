# Render Profiler Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:executing-plans. Steps use checkbox syntax.

**Goal:** Test và đo render trước/sau PR #186.
**Architecture:** Một Vitest harness alias tới source của từng Git worktree; cùng dependencies, mocks API và dữ liệu. Runner tạo hai worktree tạm, chạy tuần tự rồi tổng hợp report.
**Tech Stack:** React Profiler, Vitest, Testing Library, Node.js.
**Spec:** `docs/90_archive/superpowers/specs/2026-10-29-render-profiler-design.md`

## Global Constraints

- Không thay production code; không Playwright; không gate theo thời gian tuyệt đối.
- Ghi SHA, runtime, sample/warmup count và giới hạn jsdom trong report.

## Review Focus

- Cache được reset giữa sample; polling dừng khi hoàn thành/unmount.
- Đổi route không mở lại menu cũ; props mới phải cập nhật filter.
- Đủ sample, Profiler thực sự gọi callback, hai lockfile tương thích.

### Task 1: Harness và runner

- [x] Tạo `frontend/performance/render-profiler.test.tsx`: assert menu/filter/export thật và ghi commit snapshots.
- [x] Tạo config riêng, không đưa benchmark vào suite mặc định.
- [x] Tạo `frontend/performance/compare.mjs`: pin refs, kiểm tra lockfiles, chạy harness và ghi JSON/Markdown.
- [x] Chạy baseline tests, benchmark cả hai refs, kiểm tra report, typecheck và suite hiện tại.
- [x] Ghi kết quả và hạn chế, review diff.

Kết quả: `docs/20_engineering/frontend/render-profiler-pr186.md`.
Triển khai trực tiếp để ưu tiên nhanh. Review độc lập chỉ ra fixture export phải
đi qua PROCESSING trước COMPLETED để thực sự test interval; đã sửa và chạy lại.
Suite hiện có exit 1 vì unhandled `storage blocked`; không che lỗi hoặc sửa ngoài
phạm vi. Không sửa production. GitHub Issue/Project/PR chưa được ghi từ phiên này.

### Task 2: Playwright theo yêu cầu bổ sung

- [x] Khảo sát API contract và marker trạng thái render cho 20 màn hình.
- [x] Tạo fixture backend loopback, Redis và hai production build cùng Webpack.
- [x] Tạo browser suite 20 load + 13 action, desktop/mobile, đo từ event thật.
- [x] Review độc lập: siết marker PDF/receipt/calendar, đợi response body hoàn tất,
      đặt tên đúng khoảng thời gian thực sự đo; chạy lại cùng harness cho hai refs.
- [x] Chạy 5 mẫu + 1 warmup mỗi case/phiên bản, kiểm tra artifacts và bảng before/after.
- [x] Tổng hợp kết quả, giới hạn, trạng thái xác minh và dọn services local.

Kết quả browser: `docs/20_engineering/frontend/browser-comparison-pr186.md`.
Mỗi bản 65 case có lượt pass cuối; CSV bản trước đã chạy lại 2 viewport sau sửa
selector. Lượt đảo thứ tự 5 màn hình desktop: 5/5 pass mỗi bản. Không suy diễn
polling fixture thành tốc độ backend export, không gọi hai RAF là INP/paint vật lý.
