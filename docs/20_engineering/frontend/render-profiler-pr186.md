# Kết quả React Profiler cho PR #186

Phần Playwright bổ sung theo yêu cầu sau đó nằm trong
[báo cáo browser](browser-comparison-pr186.md).

Ngày đo: 2026-10-29. Người dùng chọn Profiler, ưu tiên nhanh; không chạy Playwright.

## Thiết lập

- Trước: `5d54e8a8aa9990887684714fbfa87f4d8abf159f`.
- Sau: `abfee211dc9db27786167fc3ab1d1c12e94cb47d`.
- Node 24.22.1, React 19.2.8, Vitest 4.1.11, jsdom.
- 20 sample đo + 5 warmup cho từng kịch bản/phiên bản; cùng lockfile và fixture.
- Chạy tuần tự, sau khi suite/typecheck kết thúc để tránh tranh CPU; chạy thêm
  thứ tự đảo ngược để kiểm tra ảnh hưởng thứ tự chạy.
- React development, không StrictMode/React Compiler. `actualDuration` dùng đồng hồ
  thật; chỉ timer scheduling được giả lập. Reset QueryClient sau mỗi sample.

## Số liệu

Median số commit và tổng `actualDuration` trên mỗi thao tác:

| Kịch bản                                     | Commit trước → sau | Median ms trước → sau | p95 ms trước → sau | Median ms khi đảo thứ tự, vẫn biểu diễn trước → sau |
| -------------------------------------------- | ------------------ | --------------------- | ------------------ | --------------------------------------------------- |
| Menu mobile đổi route rồi quay lại           | 6 → 5              | 3.919 → 3.006         | 11.768 → 9.270     | 4.156 → 2.782                                       |
| Filter nhận account prop mới và Apply        | 2 → 1              | 1.039 → 1.155         | 1.590 → 3.578      | 0.998 → 0.959                                       |
| Export mount, submit, polling đến hoàn thành | 7 → 6              | 8.369 → 11.076        | 21.748 → 22.015    | 7.825 → 9.024                                       |

Số commit giảm ở cả ba kịch bản, nhất quán khi đảo thứ tự. Menu giảm chi phí render
trong cả hai lượt. Filter giảm commit nhưng timing nhỏ và dao động, chưa đủ cơ sở
kết luận nhanh hơn. Export giảm commit nhưng tăng tổng chi phí render trong cả hai
lượt; không thể suy ra bỏ effects luôn cải thiện hiệu năng.

## Trạng thái render

- Filter cũ commit `account=` rồi mới `account=acc-1`; bản mới commit trực tiếp
  `account=acc-1`. Đây là trạng thái DOM đã commit, chưa chứng minh người dùng nhìn
  thấy một frame cũ vì jsdom không paint.
- Menu đóng khi đổi route; quay lại route cũ không mở lại menu.
- Export cả hai bản đi qua `QUEUED → PROCESSING → COMPLETED`, hiện banner file sẵn
  sàng, và ngừng gọi API polling sau khi hoàn thành. Bản mới fetch job ngay khi
  enabled; bản cũ đợi interval đầu tiên. Timer giả lập không phải latency thực.

## Xác minh và giới hạn

- Benchmark: 4/4 test pass ở mỗi phiên bản, cả hai thứ tự chạy.
- `npm run lint`: pass; Prettier cho file mới/config: pass.
- `npm test`: 94 suite pass, 1 suite skip; 1.023 test pass, 7 skip; **exit 1** do
  unhandled exception `storage blocked` trong `protected-layout.test.tsx`, test
  `reveals the shell when legacy local storage cannot be read`. Chạy riêng file
  này cũng tái hiện: 10 test pass nhưng 1 unhandled error từ
  `resolveBrowserLocale` trong `I18nProvider`. Production source giữ nguyên.
- Review độc lập phát hiện fixture export ban đầu hoàn thành ngay, chưa đo
  interval polling; đã sửa fixture qua PROCESSING và xác minh lại cả hai refs.
- Không sửa production, không thay dependency, không có thay đổi DB/config runtime.
- Chưa đo paint/layout/INP, network thật, React Compiler hay build production;
  fixture nhỏ không đại diện cho mọi màn hình trong PR. Không gate CI bằng ms.
- Bộ test được đóng gói theo issue #190; các phát hiện được theo dõi ở #187–#189.

## Chạy lại

```sh
cd frontend
npm ci
node performance/compare.mjs
```

Xem [hướng dẫn harness](../../../frontend/performance/README.md). Report thô
`frontend/artifacts/render-profiler/comparison.json` giữ mọi sample/commit/state;
`comparison.md` là bảng tự sinh. Thứ tự đảo ngược nằm trong thư mục `reverse/`.
Artifacts được gitignore; tài liệu này lưu số liệu và diễn giải để review.
