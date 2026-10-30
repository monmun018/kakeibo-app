# Đo sâu render/load sau PR #186 — 2026-10-30 JST

## Kết luận

Lượt đo xen kẽ lớn hơn **chưa xác nhận regression ổn định do refactor** trên ba
màn hình desktop. Cả ba khoảng bootstrap của chênh lệch theo cặp chứa 0; không
được diễn giải thành bằng chứng hai bản tương đương tuyệt đối.

Đã tạo ba issue từ bằng chứng đo/kiểm tra:

- [#188 — tách query keys để không tải chart code trên trang giao dịch](https://github.com/monmun018/kakeibo-app/issues/188).
- [#189 — cache có giới hạn cho Intl.NumberFormat](https://github.com/monmun018/kakeibo-app/issues/189).
- [#187 — ứng dụng trắng khi locale storage bị chặn](https://github.com/monmun018/kakeibo-app/issues/187).

## Phương pháp

- Before: `5d54e8a8aa9990887684714fbfa87f4d8abf159f`.
- After: `abfee211dc9db27786167fc3ab1d1c12e94cb47d`.
- Cùng các build Next 16.3.3 production/Webpack/React Compiler đã dùng trước,
  Node 24.22.1, Chromium 140.0.7339.16; desktop 1440×900; không throttle.
- BFF và Redis/auth local thật; API fixture delay 30ms, 24 giao dịch, 2 tài khoản.
- 30 cặp cho mỗi route, 5 cặp warmup. Context mới cho từng mẫu, thứ tự version
  luân phiên AB/BA, thứ tự ba route xoay vòng; 180 mẫu timing chính thức.
- Timing: navigation start đến response body và target DOM sẵn sàng +2 RAF.
  Không phải INP/paint vật lý, không bảo đảm animation đã kết thúc.
- Ghi riêng 3 CPU profile + Chrome trace cho mỗi route/version: 18 profile/trace,
  loại khỏi mẫu timing. Sampling interval 1ms. CDP Performance metrics đo script,
  task, style, layout; các category trace có thể lồng nhau, không cộng vào total.
- Có instrumentation fetch-body và số lần đọc storage giống nhau ở hai bản;
  các số tuyệt đối không so trực tiếp với lượt 5 mẫu trước. Host đã khởi động lại
  giữa hai phiên, nên chỉ dùng đối chứng trong cùng lượt để kết luận.

## Kết quả đối chứng base/head

Đơn vị ms; median 30 mẫu/version. Paired delta là median của 30 hiệu sau-trước,
khác phép trừ hai median riêng. Khoảng percentile bootstrap 95% dùng 10.000
resample theo cặp, seed 42; chỉ mô tả bất định trong môi trường thử này.

| Route               | Median trước → sau | Paired delta | Bootstrap 95% của paired delta |
| ------------------- | -----------------: | -----------: | -----------------------------: |
| `/transactions`     |      489,5 → 496,1 |         +2,5 |                  [-9,5; +13,7] |
| `/transactions/new` |      483,0 → 481,3 |         -9,8 |                 [-42,0; +16,7] |
| `/accounts`         |      407,8 → 402,1 |         -0,2 |                 [-31,0; +18,0] |

Median delta của các block 10 cặp cũng đổi dấu, cho thấy kết luận từ lượt nhỏ
trước đó chưa đủ vững. Không tạo issue mang tên “PR #186 gây regression” khi
chưa có bằng chứng lặp lại phù hợp.

| Route               | ScriptDuration trước → sau | TaskDuration trước → sau | Request API hữu hạn trước → sau |
| ------------------- | -------------------------: | -----------------------: | ------------------------------: |
| `/transactions`     |              134,2 → 132,3 |            359,3 → 356,5 |                           4 → 4 |
| `/transactions/new` |              128,5 → 116,6 |            360,6 → 354,8 |                           3 → 3 |
| `/accounts`         |              111,8 → 113,2 |            279,1 → 286,5 |                           2 → 2 |

TTFB median khoảng 9–11ms. API đầu tiên bắt đầu khoảng 191–286ms trong hai bản,
cho thấy phần tải/chạy JS và khởi tạo client nằm trước data fetch. Không thấy
tăng số API call của head ở ba route trong kịch bản này. Paint trong các trace
chỉ vài ms; EvaluateScript/FunctionCall và style/layout đều đáng kể, nhưng không
thể gán riêng toàn bộ thời gian đó cho React hydration từ trace minified.

## Thử nghiệm tối ưu import (#188)

Candidate trong worktree disposable `/workspace/kakeibo-browser-candidate`, dựa
trên head, chỉ thay 4 import keys ở `transactions/queries.ts`: từ `../feature`
sang `../feature/queries`. Không merge/push. Đây là spike xác nhận dependency
graph; issue yêu cầu thiết kế public entrypoint nhẹ phù hợp boundary policy.

Đối chứng **head gốc → candidate**, 20 cặp/route, 3 warmup, cùng cách chạy xen kẽ:

| Metric                              |              Head gốc |             Candidate |
| ----------------------------------- | --------------------: | --------------------: |
| JS encoded trên hai route giao dịch | 518.553 B (506,4 KiB) | 388.936 B (379,8 KiB) |
| JS decoded                          |           1.748.065 B |           1.308.712 B |
| JS resources                        |                    28 |                    27 |
| `/transactions` ready median        |               508,7ms |               459,2ms |
| `/transactions/new` ready median    |               487,9ms |               417,2ms |
| `/accounts` control ready median    |               378,6ms |               381,7ms |

Giảm 25% encoded JS. Chunk `6009-98a50cfa67e419cd.js` (~108,2 KiB encoded) chứa
Recharts/AreaChart biến mất khỏi requests của hai trang giao dịch. Source path:
queries lấy keys từ analytics/calendar barrel, trong khi barrel re-export cả
DashboardClient/CalendarScreen. DashboardClient import Recharts.

Paired delta candidate-head:

- Giao dịch: -44,6ms; bootstrap 95% [-67,4; -19,0].
- Tạo giao dịch: -70,1ms; [-116,1; -50,4].
- Tài khoản control: -4,0ms; [-20,7; +11,8].

API counts giữ nguyên. Các target DOM và kiểm tra pageerror/console/HTTP pass.
Đây là tác động lab có kiểm chứng; chưa chạy toàn bộ mutation/boundary suite của
candidate nên không coi spike là bản sửa sẵn sàng merge. Chi phí thừa đã có ở cả
base/head, không phải hậu quả mới của PR #186.

## Hotspot định dạng tiền (#189)

CPU profile đối chiếu frame `n`, chunk `7861-9bd1567b9e849801.js`, column 11863
với source `formatMoney`: helper tạo `new Intl.NumberFormat` rồi gọi `.format`
mỗi lần. Trên trang giao dịch head, frame có sampled self time khoảng
26,2 / 33,3 / 35,1ms ở ba trace. Không quy toàn bộ self time riêng cho constructor.

Microbenchmark browser 30 mẫu + 5 warmup, 1.000 giá trị/mẫu, 9 tổ hợp locale/currency
(en-US/ja-JP/vi-VN × JPY/USD/VND), hai nhánh xen kẽ và tạo cùng cache key:

- Tạo formatter mỗi lần: median 20,7ms.
- Reuse formatter (Map tối đa 9 entry/mẫu): median 1,1ms.
- Output của các mẫu bằng nhau.

Chưa thay helper production, chưa đo page-level của cache. Issue yêu cầu cache
có giới hạn, key toàn bộ resolved Intl options và kiểm tra precision/sign/compact/
fallback. Không ngoại suy mức tiết kiệm microbenchmark thành tốc độ trang.

## Storage fault injection (#187)

Thay `Storage.prototype.getItem` trong context test để ném SecurityError trước
navigation. `/accounts` ở cả hai bản có pageerror, body text rỗng, Cash không
xuất hiện sau 1,5s, không có HTTP error. Điều này cũng giải thích lỗi unhandled
`storage blocked` từng ghi nhận trong Vitest; là bug có từ trước, không gán cho
refactor. `resolveBrowserLocale` và `setLang` cần fallback khi storage không dùng
được. Chưa thử patch/fix vì yêu cầu hiện tại là điều tra và lập issue.

## Tái hiện và artifacts

Sau setup hai app/Redis/fixture theo [browser README](../../../frontend/performance/browser/README.md):

```sh
node performance/browser/deep-profile.mjs
node performance/browser/analyze-deep.mjs
node performance/browser/money-intl-microbench.mjs
```

Các biến tùy chọn: `DEEP_PAIRS`, `DEEP_WARMUPS`, `DEEP_BEFORE_URL`, `DEEP_AFTER_URL`,
`DEEP_REPORT_DIR`. Candidate dùng 3102→3103 và thư mục output riêng `candidate/`;
nhãn before/after trong JSON candidate tương ứng head gốc/candidate.

`frontend/artifacts/deep-profile/` giữ raw.json, summary.json, 18 `.cpuprofile`,
18 Chrome `.trace.json`, ảnh; `candidate/` có 120 timing samples và 18 profile/
trace riêng; money-intl-microbench.json có toàn bộ mẫu. Tổng 300 timing samples,
36 CPU profiles/Chrome traces, ngoài warmup/microbenchmark/fault probes.
Mở CPU profile bằng Chrome DevTools Performance/JavaScript profiler; trace JSON
bằng Performance panel hoặc Perfetto. Artifacts chưa upload; GitHub issues ghi
số liệu và bước tái hiện tự chứa, không dẫn giả tới file chưa có trên remote.
