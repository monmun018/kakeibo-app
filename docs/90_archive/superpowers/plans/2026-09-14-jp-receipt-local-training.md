# Kế hoạch JP receipt: heuristic → local KIE với JaWildText

> Trạng thái: đề xuất để triển khai; chưa train, chưa thay đổi runtime, chưa kết luận sẵn sàng production.
> Ngày: 2026-09-14. Cơ sở code: PR #141 tại `9c376d2580ea0ada1a72ceadf35538e63eab42f8`, đã đối chiếu với remote trong ngày. Workspace hiện tại không ở commit này; khi triển khai phải bắt đầu từ head PR đã xác minh, không dùng bản checkout cũ.

**Goal:** Chuyên biệt receipt extraction cho Nhật Bản; thay quyết định chọn trường bằng model KIE chạy trên hạ tầng riêng. VN và EN chưa được hỗ trợ về nhận dạng hóa đơn.

**Architecture:** OCR tiếng Nhật → text và tọa độ → bộ tạo ứng viên JP → model xếp hạng ứng viên theo trường → kiểm tra quy tắc JP và ngưỡng cần người kiểm tra → draft có evidence. Spring nhận kết quả này làm nguồn duy nhất trong chế độ `jp-local`, không parse lại bằng heuristic/Gemini.

**Tech stack đề xuất:** PaddleOCR hiện có, Python/FastAPI, CatBoost ranker CPU, Spring Boot, Next.js. Chốt phiên bản thư viện và trọng số OCR qua smoke test trước khi tạo dữ liệu train.

**Spec:** Phần 1–5 của tài liệu này là đặc tả phạm vi và thiết kế; phần 6 là backlog thực thi.

**Global constraints:** Chỉ lập kế hoạch trong lần thay đổi này. Không tự train/deploy/commit. Không sửa các thay đổi sẵn có trong workspace. Không gửi ảnh hoặc text hóa đơn đến dịch vụ AI bên ngoài khi chạy `jp-local`. Không tự ghi sổ từ dự đoán model.

## 1. Chốt phạm vi sản phẩm

| Hạng mục | V1 |
|---|---|
| Profile nhận dạng | `jp-receipt-v1`, thị trường `JP`, locale `ja-JP` |
| Trường được train | Tên cửa hàng, ngày giao dịch, tổng tiền |
| Trường phụ | Thuế: giữ nhãn, đo baseline, chỉ bật dự đoán khi đạt gate riêng |
| Currency | JPY là mặc định profile có ghi nguồn; không coi là nhãn học từ dataset |
| Địa chỉ, mã hóa đơn, giờ, line items | Giữ nguyên nhãn để mở rộng sau; chưa cam kết model V1 hỗ trợ |
| Hóa đơn VN/EN | `UNSUPPORTED_LOCALE`; không fallback dịch vụ đa ngôn ngữ |
| Giao diện vi/en/ja | Giữ nguyên; ngôn ngữ UI không quyết định quốc gia hóa đơn |
| Xác nhận giao dịch | Người dùng kiểm tra draft; không tự động posting |

“JP-only” không đồng nghĩa “chỉ chấp nhận chữ Nhật”. Receipt Nhật có tên thương hiệu Latin, chữ `TOTAL` hoặc số vẫn thuộc phạm vi. Không reject chỉ vì thiếu kana; trường hợp không xác định được trả `NEEDS_REVIEW`. Locale người dùng chọn khác JP bị chặn rõ; ảnh mâu thuẫn mạnh với profile cũng phải được cảnh báo. Bộ nhận diện ngoài phạm vi chỉ là hàng rào hỗ trợ, không cam kết phân loại mọi ngôn ngữ chính xác.

Ảnh đơn là phạm vi benchmark ban đầu. PDF có text, PDF scan, nhiều trang/nhiều ảnh chỉ được công bố hỗ trợ sau khi chạy qua cùng JP extractor và kiểm chứng page/evidence. Trong giai đoạn chuyển tiếp, loại tài liệu chưa kiểm chứng phải hiện hạn chế qua capabilities, không âm thầm quay về parser cũ. Không cộng tổng của nhiều ảnh khi chưa phân biệt một hóa đơn nhiều trang với nhiều hóa đơn khác nhau.

## 2. Dataset và giao thức chống rò rỉ

### Dữ kiện đã xác minh

`llm-jp/jawildtext`, config `receipt_kie`, có 1.151 mẫu và chỉ cung cấp split tên `train`. Tác giả định hướng đây là **benchmark đánh giá**, không phải một bộ train/test đã chia sẵn. Có ảnh, polygon/text, nhãn trường và `polygon_ids`; nhãn bao gồm cửa hàng, địa chỉ, mã, ngày, giờ, tổng, thuế và các dòng hàng. Không có nhãn currency. Card ghi Apache-2.0. [Dataset card](https://huggingface.co/datasets/llm-jp/jawildtext).

Pin revision dữ liệu: `627ca7ea7c224ffe1accff8737991fc2240784fa`. Khi dùng để train, kết quả phải được gọi là **đánh giá nội bộ trên custom split JaWildText**, không phải thành tích trên benchmark nguyên bản chưa từng thấy.

### Cách chia tập

1. Tải riêng `receipt_kie` theo revision; giữ ảnh gốc, mọi annotation, ID, checksum và license/citation. Không đưa ảnh, cache, model lớn vào Git.
2. Lập registry các mẫu từng dùng trong benchmark/tuning. PR có script/report dùng 200 mẫu; coi chúng là đã tiếp xúc trong phát triển cho đến khi xác minh ngược lại. Xác định bằng `image_id`, không chỉ số thứ tự ảnh.
3. Nhóm ảnh trùng/gần trùng, crop, augmentation và các trang cùng hóa đơn. Kiểm tra nhóm layout/cửa hàng để có đánh giá trên template chưa thấy; không dùng ID cửa hàng làm feature ghi nhớ.
4. Mục tiêu khoảng 65% train / 15% dev / 20% blind test, nhưng số lượng cuối phụ thuộc nhóm và audit. Mẫu/nhóm đã tiếp xúc chỉ ở train/dev. Nếu không đủ nhóm chưa tiếp xúc thì phải thu thập test mới, không đổi nhãn tập cũ thành “blind”.
5. Lưu `split_manifest.json` bất biến: revision, seed, ID, group, exposure, hash. CI kiểm tra giao tập và fingerprint. Chỉ người/quy trình đánh giá cuối được mở nhãn blind test trong giai đoạn tuning.
6. Mọi augmentation chỉ sinh từ train sau khi split. Từ điển cửa hàng, thống kê và feature encoding chỉ fit từ train.

Script `scripts/download-jawildtext-benchmark.py` ở head đã kiểm tra đang xuất bộ 200 mẫu bị rút gọn và gán `currency: "JPY"`. Không dùng output này làm nguồn nhãn train chuẩn: nó bỏ liên kết polygon/trường cần cho supervised KIE. JPY gán sẵn không được tính thành accuracy nhận dạng currency.

### Dữ liệu vào model

- Chạy **OCR thực tế đã pin** trên ảnh để lấy text, confidence và box; không lấy text GT thay cho OCR khi đo end-to-end.
- Polygon/text GT chỉ dùng ở bước tạo nhãn và đánh giá. Bộ sinh ứng viên chỉ nhận OCR output, không được đọc annotation.
- Ghép nhãn bằng giá trị chuẩn hóa và overlap/vị trí polygon. Giá trị giống nhau ở dòng tiền khách đưa và tổng tiền phải phân biệt bằng evidence.
- Tách rõ `field_absent`, `annotation_unknown`, `ocr_miss` và `candidate_miss`. Không biến nhãn thiếu thành số 0 hoặc dạy model chọn sai ứng viên khi đáp án không tồn tại.
- Cache gắn image hash, OCR version/model hash, preprocessing version. Thay OCR phải dựng lại cache và đánh giá lại model KIE.

## 3. Thiết kế model và quy tắc JP

### Hướng chọn

| Phương án | Quyết định |
|---|---|
| Chỉ mở rộng heuristic JP | Dùng làm baseline và bộ tạo ứng viên; chưa đáp ứng mục tiêu học từ dữ liệu |
| OCR cố định + supervised candidate ranker | **Chọn cho V1**: học cách chọn trường từ text và layout, thuận lợi thử nghiệm trên CPU |
| Fine-tune OCR/layout model/VLM | Nhánh tiếp theo nếu OCR hoặc candidate recall đặt trần thấp; chưa mặc định cần GPU/LLM |

Đề xuất dùng một CatBoost ranker cho mỗi trường core; đây là lựa chọn thiết kế dựa trên quy mô dữ liệu và pipeline đang có, chưa phải kết quả thực nghiệm. CatBoost cung cấp API train/inference cho ranking. [Tài liệu chính thức](https://catboost.ai/docs/en/concepts/python-reference_catboostranker).

### Ứng viên và feature

- Tạo span một/nhiều dòng cho merchant, cụm ngày và số tiền; thêm ứng viên `NULL` để model có thể từ chối.
- Feature: vị trí tương đối trên trang, độ cao chữ, OCR confidence/missing-confidence flag, khoảng cách tới keyword, cùng dòng/cột, loại ký tự, mẫu ngày/tiền, quan hệ với các số lân cận. Giới hạn số ứng viên có báo cáo recall trước/sau pruning.
- Không dùng tên cửa hàng ground truth, `image_id`, số thứ tự dataset hoặc split làm feature.
- Tổng tiền: phân biệt `合計`, `お買上計`, `領収金額` với `小計`, `お預り`, `お釣り`, số điểm, giảm giá, thanh toán thẻ. Đây là feature/ngữ cảnh, không phải “keyword đầu tiên thắng”.
- Thuế: phân biệt dòng 8%/10%, nội thuế/ngoại thuế; không mặc định cộng thuế lần nữa vào tổng. Chỉ kiểm tra phép tính khi có đủ bằng chứng, không tự suy diễn field thiếu.
- Ngày: full-width/NFKC, năm-tháng-ngày, niên hiệu khi có marker rõ, ngày hợp lệ theo lịch. Không tự lấy năm hiện tại cho ngày thiếu năm; không nhầm điện thoại hoặc mã giao dịch.
- Tiền: chuẩn hóa dấu phân cách có xét ngữ cảnh, dùng decimal/integer yen, giữ raw text. Không áp dụng thay dấu chấm/phẩy toàn cục vì dễ biến ngày hoặc số thập phân thành tiền.
- Merchant: không mặc định lấy dòng đầu; xét logo/OCR bị thiếu, chi nhánh, địa chỉ và số điện thoại. Giữ tên chi nhánh khi nhãn có; không dùng chuẩn hóa mạnh để làm đẹp điểm số.

### Train, confidence, artifact

- Query group cho ranking là `(receipt_id, field)`; relevance dương khi giá trị **và** nguồn evidence phù hợp. Nếu không có ứng viên đúng, label `NULL`, đồng thời ghi nhận lỗi OCR/candidate riêng. Không chèn đáp án GT vào tập ứng viên.
- Thử nghiệm nhỏ có seed cố định: depth 4/6, iterations tối đa 300/600, learning rate 0.03/0.1; early stopping trên dev. Chọn bằng metric trường và lỗi nghiêm trọng, không chỉ ranking loss. Chạy lại cấu hình thắng với 3 seed để kiểm tra độ ổn định.
- Score ranker hoặc chênh lệch top-1/top-2 **không phải xác suất**. Fit bộ hiệu chỉnh confidence từ dự đoán out-of-fold có group trên train; dùng dev chọn ngưỡng abstain, rồi khóa trước test.
- Mỗi prediction mang value, raw text, region IDs, page, confidence đã hiệu chỉnh và source. Nếu chưa hiệu chỉnh được đáng tin cậy thì không quảng bá confidence là xác suất và không bật chế độ “high confidence”.
- Artifact gồm model từng trường, feature schema/version, normalizer/candidate version, OCR model hash, calibrator, threshold, split hash, Git SHA, dependency lock, metrics, license và model card.
- Chỉ load artifact tin cậy có checksum; không nhận đường dẫn/model upload từ request. Thử nghiệm đầu CPU; đo RAM/latency trước khi quyết định tài nguyên production.

## 4. Tích hợp vào PR #141: một nguồn kết quả JP

Luồng đích:

```text
ReceiptRunExecutionService (giữ lease/retry/audit)
  → ReceiptOcrPort: JpLocalOcrProcessor
  → FastAPI /process [schema v2, profile jp-receipt-v1]
  → preprocess + Japanese OCR → JP candidates → local rankers → validation
  ← fields + evidence + extractionStatus + model/profile versions
  → lưu draft/review; không gọi lại text parser trong jp-local
```

Các vấn đề phải xử lý trước khi có thể gọi là “local đã train”:

| Hiện trạng đã đọc từ PR | Thay đổi cần thiết |
|---|---|
| `ReceiptTextParserConfiguration`: `heuristic` và `local` cùng trỏ heuristic | Thêm processing mode riêng `jp-local`; không đổi tên alias rồi coi là model |
| `ReceiptRunExecutionService` ưu tiên dữ liệu parser sau OCR | `jp-local` nhận structured result trực tiếp, không để parser ghi đè value/evidence |
| `/ocr/image` trả text/evidence, `/process` trả contract khác | Adapter riêng cho `/process`; không chỉ thay URL trong adapter text cũ |
| Hai nơi tự đoán trường: `main.py` và `ppocr_adapter.py` | Dùng chung JP extractor; endpoint cũ không có đường lách chọn heuristic đa ngôn ngữ |
| `ProcessResponse` chưa biểu diễn đầy đủ status/model provenance | Version hóa schema; lỗi/unsupported/abstain không bị serialize thành thành công rỗng |
| Production compose mặc định có Gemini | JP mode không gọi Gemini dù key tồn tại; không silent fallback khi model lỗi |

Cấu hình đề xuất mới: `RECEIPT_OCR_PROCESSING_MODE=jp-local`, `RECEIPT_OCR_PROFILE=jp-receipt-v1`, `RECEIPT_OCR_LOCAL_PROCESS_URL`, và `RECEIPT_KIE_MODEL_DIR` phía Python. Tên này là thiết kế, **chưa phải cấu hình đang hoạt động**. Chế độ legacy giữ riêng để rollback có chủ đích; không dùng VN/EN legacy làm fallback trong JP mode.

Contract v2 tối thiểu:

```json
{
  "schemaVersion": "2.0",
  "profile": "jp-receipt-v1",
  "extractionStatus": "NEEDS_REVIEW",
  "modelVersion": "jp-kie-v1",
  "fields": {
    "totalAmount": {
      "value": "1343",
      "source": "local_model",
      "confidence": null,
      "regionIds": ["p1-r12"]
    },
    "currency": {
      "value": "JPY",
      "source": "profile_default",
      "confidence": null,
      "regionIds": []
    }
  }
}
```

Ví dụ trên minh họa field contract; response đầy đủ phải có `regions`, `pages`, `warnings`, OCR/preprocessing/artifact version. Currency có ký hiệu rõ thì ghi `source=ocr_evidence`; nếu xuất hiện ngoại tệ mâu thuẫn profile thì review/unsupported, không ép thành JPY.

Chuẩn box API giữ `[ymin,xmin,ymax,xmax]` theo 0–1000 như hệ thống hiện tại; nội bộ ghi rõ pixel `x,y`. EXIF/resize/crop/PDF rendering phải có transform về ảnh hiển thị. Không attach box heuristic cũ vào value model mới.

`extractionStatus` tách khỏi lifecycle job: `OK`, `NEEDS_REVIEW`, `UNSUPPORTED_LOCALE`, `FAILED`. Unsupported là trạng thái cần thao tác người dùng, không retry vô hạn; lỗi transient dùng cơ chế retry hiện tại. Nếu thêm dữ liệu persistence thì có Flyway migration, mapping và test đọc dữ liệu cũ. Kết quả lỗi không được xóa draft hoặc sửa tay đã lưu.

## 5. Đánh giá và điều kiện phát hành

### Sửa phép đo trước khi train

- So sánh số tiền bằng decimal chuẩn hóa: `1343`, `1343.0` là cùng giá trị; thiếu/invalid không tương đương 0.
- Ngày so sánh ISO date hợp lệ. Merchant dùng NFKC và whitespace policy cố định; báo cáo raw/normalized riêng nếu cần, không bỏ chi nhánh tùy tiện.
- Mẫu lỗi OCR/API, timeout và abstain vẫn nằm trong mẫu số accuracy của field có GT. Báo cáo riêng field không có nhãn; không chỉ tính trên các lần chạy thành công.
- Báo cáo candidate recall, field exact match, joint exact match ba field core, evidence correctness, coverage, lỗi theo layout và OCR CER. CER chuẩn không ép trần 1; nếu cần similarity giới hạn thì đặt tên khác.
- So sánh ba baseline trên **cùng split và OCR**: heuristic hiện tại, heuristic JP, JP local ranker. GT-text oracle chỉ là chẩn đoán giới hạn OCR và phải tách khỏi end-to-end.
- Báo cáo metric nội bộ tách khỏi F1 benchmark của tác giả; không gắn tên metric chính thức nếu chưa tái hiện scorer/protocol tương ứng.
- Đo latency cả OCR+KIE và API upload→draft, p50/p95, cold/warm, concurrency, CPU/RAM, timeout; số đo adapter đơn không thay thế số đo production.

### Gate đề xuất, không phải lời hứa model sẽ đạt

| Chỉ số / điều kiện | Mục tiêu V1 |
|---|---|
| Candidate recall trên dev cho total/date | ≥98%; nếu thấp thì sửa OCR/candidate trước khi tăng model |
| Total exact match trên blind test | ≥95% |
| Date exact match trên blind test | ≥95% |
| Merchant exact match trên blind test | ≥90% |
| Joint exact match merchant+date+total | Bắt buộc công bố; không được gọi “95% toàn hóa đơn” nếu joint chưa đạt 95% |
| Total ở nhóm high-confidence | Precision ≥99% đồng thời coverage ≥80%; nếu chưa đủ bằng chứng thì không bật nhãn high-confidence |
| Tax | Chỉ bật khi exact match ≥90% trên tập có nhãn; nếu không thì để manual/không cam kết |
| So với heuristic JP | Báo cáo chênh lệch paired; không phát hành model nếu làm total/date kém đi |
| Contract, evidence, không cloud fallback | Regression suite bắt buộc pass |
| Hiệu năng | Trên máy mục tiêu: local KIE tăng p95 ≤10% so với OCR-only; E2E nằm trong timeout/SLO đã chốt trước rollout |

Mọi tỷ lệ đi kèm tử số/mẫu số và khoảng tin cậy 95%; dùng bootstrap theo group khi so sánh model. Một tập test khoảng 200 mẫu không chứng minh độ tin cậy 99% ngoài production. Phải báo cáo cả precision và coverage để không tăng điểm bằng cách bỏ qua đa số hóa đơn.

Sau blind test, kiểm tra thêm mục tiêu 100 hóa đơn JP thực tế mới có quyền sử dụng, không dùng để tuning trước nghiệm thu: konbini, siêu thị, nhà hàng, drugstore, hóa đơn dài, nghiêng/mờ, thuế nhiều mức, logo khó đọc. Đây là test miền triển khai và UX, không thay thế holdout. Thêm bộ negative nhỏ VN/EN và JP có chữ Latin để kiểm tra unsupported/false rejection; không coi đó là huấn luyện hỗ trợ VN/EN.

## 6. Backlog thực thi theo thứ tự

Các đường dẫn dưới đây là đường dẫn repo ở PR head; file mới được ghi rõ. Lệnh CLI mới là **giao diện cần xây dựng**, không phải lệnh đã tồn tại hoặc đã chạy. Mỗi task: viết regression test → xác nhận fail đúng lý do → triển khai tối thiểu → chạy lại suite liên quan.

### Task 1 — Khóa contract JP-only và baseline commit

**Files:** `docs/10_product/workflows/receipt-ocr.md`, `docs/20_engineering/api/receipt-ocr-api-and-processing.md`; mới `ocr-service/tests/test_jp_profile_contract.py`.

- [ ] Xác minh lại PR head khi bắt đầu; làm trong workspace sạch/isolation, giữ nguyên dirty changes hiện có.
- [ ] Ghi matrix format/locale/field hỗ trợ theo phần 1; định nghĩa status, currency provenance, capabilities và giới hạn PDF.
- [ ] Tạo contract fixtures JP hợp lệ, JP Latin-brand, vi-VN, en-US, unknown; VN/EN không đi vào parser fallback.
- [ ] Test schema v1/v2 tương thích có chủ đích; không nhận thiếu model/profile version như kết quả JP model thành công.

**Verify:** Trong `ocr-service`, `python -m pytest tests/test_jp_profile_contract.py`. Ban đầu phải đỏ vì chưa có profile contract.

### Task 2 — Dữ liệu chuẩn và split sạch

**Files mới:** `scripts/prepare-jawildtext-jp.py`, `ocr-service/training/__init__.py`, `ocr-service/training/data.py`, `ocr-service/tests/test_jp_training_data.py`, `ocr-service/requirements-training.txt`. **Sửa:** `.gitignore`, tài liệu cách dùng script benchmark cũ.

- [ ] Ingestion nhận `--revision`, `--subset receipt_kie`, `--output`; pin checksum và giữ đầy đủ `fields`/`polygons`.
- [ ] Tạo exposure registry; loại nhóm đã dùng của bộ 200 mẫu khỏi blind test; audit duplicate/layout và đóng băng split manifest.
- [ ] Test không thất lạc polygon IDs, nhóm không giao tập, crop chỉ vào train, không sinh currency GT và không để annotation đi vào feature input.
- [ ] Dependency train tách runtime; ghi rõ dung lượng thật sau tải. Không tải cả config board/handwriting.

**Verify:** `python -m pytest tests/test_jp_training_data.py`; chạy ingestion hai lần cho manifest giống nhau. Deliverable: manifest, data audit, thống kê split và provenance, không phải model.

### Task 3 — Sửa scorer và đo trần OCR

**Files:** `ocr-service/app/metrics.py`, `ocr-service/app/benchmark.py`, `ocr-service/tests/test_benchmark_metrics.py`; mới `ocr-service/training/ocr_cache.py`, `ocr-service/tests/test_jp_benchmark.py`.

- [ ] Regression: `1343 == 1343.0`, `missing != 0`, date invalid, normalize merchant, timeout vẫn ở mẫu số, unknown GT báo riêng, CER không truncate.
- [ ] Pin OCR engine/trọng số thực sự load được trên CPU; test ảnh JP trước khi chạy toàn bộ. Không coi tên model trong config là bằng chứng trọng số đã sẵn có.
- [ ] Cache OCR và transform, giữ confidence thiếu thay vì tự gán 1.0; chạy heuristic hiện tại trên train/dev trước.
- [ ] Lập error breakdown OCR miss / candidate miss / ranking miss / normalization / evidence. Không mở blind test để debug.

**Verify:** `python -m pytest tests/test_benchmark_metrics.py tests/test_jp_benchmark.py tests/test_ocr_engine.py tests/test_ocr_normalization_contract.py`. Deliverable: baseline dev tái lập được và danh sách lỗi ưu tiên theo số mẫu ảnh hưởng.

### Task 4 — JP candidates, chuẩn hóa và label alignment

**Files mới:** `ocr-service/app/jp_kie/{__init__,contracts,normalize,candidates,features}.py`, `ocr-service/training/labels.py`, `ocr-service/tests/test_jp_candidates.py`, `ocr-service/tests/test_jp_labels.py`.

- [ ] Tách hàm `generate_candidates(ocr_document, field)` không nhận GT; `align_labels(candidates, annotations)` chỉ có trong training.
- [ ] Test hard negatives: subtotal vs total, cash/change, point, tax 8/10%, cùng một số ở nhiều dòng, điện thoại vs ngày, năm thiếu, merchant nhiều dòng.
- [ ] `NULL` đúng khi ứng viên thiếu; không “chữa” OCR bằng câu trả lời GT. Đo recall trên dev trước/sau giới hạn ứng viên.
- [ ] Golden tests box sau EXIF/resize và NFKC không làm mất quan hệ với raw region.

**Verify:** `python -m pytest tests/test_jp_candidates.py tests/test_jp_labels.py`. Nếu recall total/date dưới 98%, ưu tiên khắc phục nguyên nhân trước Task 5; không che bằng training score.

### Task 5 — Train ranker local và khóa artifact

**Files mới:** `ocr-service/training/{train,evaluate,calibrate}.py`, `ocr-service/app/jp_kie/{ranker,extractor,artifact}.py`, `ocr-service/tests/test_jp_ranker.py`, `ocr-service/tests/test_jp_artifact.py`.

- [ ] Train per-field, grouped candidate rows, seed/hyperparameter budget theo phần 3. Thêm JP heuristic baseline cùng feature/candidate đầu vào.
- [ ] Test loss group không trộn receipt; model có thể chọn `NULL`; feature schema lệch hoặc model hash sai phải fail rõ.
- [ ] Fit calibration bằng grouped out-of-fold train, chọn threshold ở dev. Freeze model/normalizer/threshold trước blind test.
- [ ] Load/save round-trip giữ predictions; model card ghi limitation, metrics, exact dataset/OCR revisions và chi phí đo thực tế.
- [ ] Chỉ mở blind test sau khi khóa cấu hình. Nếu không đạt, ghi thất bại; khi tiếp tục dùng lỗi test để sửa thì tập đó trở thành dev và phải có test mới.

**CLI cần xây dựng**, chạy từ `ocr-service` sau khi hoàn thành Task 2–5:

```bash
python -m training.train --manifest data/jp-receipt/split_manifest.json --split train --validation-split dev --output artifacts/jp-kie-v1
python -m training.evaluate --manifest data/jp-receipt/split_manifest.json --split dev --artifact artifacts/jp-kie-v1
python -m pytest tests/test_jp_ranker.py tests/test_jp_artifact.py
```

Deliverable: artifact ứng viên + báo cáo so sánh baseline, không tự động thay artifact production.

### Task 6 — FastAPI dùng JP extractor chung

**Files:** `ocr-service/app/{schemas,pipeline,main}.py`, `ocr-service/app/adapters/ppocr_adapter.py`, `ocr-service/requirements.txt`; mới `ocr-service/tests/test_jp_pipeline.py`.

- [ ] Implement contract v2, extractor chung cho đường JP; mapping schema cũ chỉ trong chế độ legacy rõ ràng.
- [ ] Giữ value/evidence/confidence/provenance cùng nhau. Field không hỗ trợ không ghi đè dữ liệu người dùng bằng mảng rỗng.
- [ ] Test model mất/không tương thích, OCR fail, low confidence, unsupported; assert không gọi Gemini/VLM remote.
- [ ] Health/readiness kiểm tra model đã load và phiên bản phù hợp; model hỏng không trả `OK` với fields rỗng.

**Verify:** `python -m pytest tests/test_jp_pipeline.py tests/test_api_pipeline.py tests/test_adapters.py`; smoke container với chặn egress inference bên ngoài, model đã được đóng gói/cache trước startup.

### Task 7 — Spring nhận structured result, không parse lần hai

**Files:** `backend/src/main/java/kakeibo/contexts/receipt/application/ReceiptRunExecutionService.java`, `application/port/ReceiptOcrPort.java`, `infrastructure/ocr/ReceiptOcrProperties.java`, `infrastructure/llm/ReceiptTextParserConfiguration.java` dưới context receipt; mới `infrastructure/ocr/JpLocalOcrProcessor.java` và `infrastructure/ocr/ReceiptProcessingModeConfiguration.java` cùng context. Sửa capabilities/API DTO và persistence mapping nếu contract mới cần lưu thêm.

**Tests mới:** `backend/src/test/java/kakeibo/contexts/receipt/infrastructure/ocr/JpLocalOcrProcessorTest.java`, `backend/src/test/java/kakeibo/contexts/receipt/application/ReceiptRunExecutionJpLocalTest.java`.

- [ ] Chọn implementation `ReceiptOcrPort` theo mode; legacy/local heuristic alias không bị hiểu nhầm là trained model. Không yêu cầu Gemini credential để khởi động JP mode.
- [ ] Adapter gọi `/process` đúng schema, timeout/auth/payload contract; giữ sourceObjectKey, page, coordinates và artifact version.
- [ ] Assert parser không được gọi trong JP mode, kể cả model fail; unsupported không retry vô hạn. Giữ lease, idempotency, event, audit và bảo vệ manual edits.
- [ ] Audit cả endpoint legacy/retry và `ReceiptJobProcessor`; không để một đường ingress bỏ qua profile policy.
- [ ] Contract persistence backward-compatible; nếu đổi schema DB thì thêm Flyway migration và regression đọc draft cũ.
- [ ] Test PDF/text/scanned/multi-page theo capability: cùng canonical extraction hoặc báo chưa hỗ trợ, không quietly parse khác pipeline.

**Verify**, trong `backend`:

```bash
./gradlew test --tests '*JpLocal*' --tests '*ReceiptRunLeaseTest' --tests '*ReceiptPostingConcurrencyTest' --tests '*ReceiptControllerTest'
./gradlew spotlessCheck
```

Sau test mục tiêu, chạy toàn bộ `./gradlew test` trước tích hợp.

### Task 8 — UI JP-only, nghiệm thu và rollout có rollback

**Files:** `frontend/src/features/receipts/{api,model,status}.ts`, `ReceiptInboxScreen.tsx`, `ReceiptDetailScreen.tsx`, `components/ReceiptReviewForm.tsx`, `frontend/src/i18n/translations.ts`, receipt tests trong `frontend/src/__tests__`; `docker-compose.yml`, `docker-compose.prod.yml`, `ocr-service/deploy/{README.md,ocr.env.example}`, Jenkins pipeline hiện hữu. **Doc mới:** `docs/30_operations/receipt-ocr-validation/jp-local-acceptance.md`.

- [ ] Hiển thị “Hỗ trợ hóa đơn Nhật; hóa đơn VN/EN chưa hỗ trợ” bằng từng ngôn ngữ UI. Đọc capabilities thực tế; không quảng bá line items/PDF ngoài phạm vi.
- [ ] Unsupported/low confidence có hướng nhập/sửa tay, không vòng lặp retry. JPY mặc định hiển thị là mặc định cần xác nhận nếu không có evidence.
- [ ] Chạy bộ 100 receipt JP mới và negative suite VN/EN/Latin-brand JP; đối chiếu cả giá trị và overlay, autosave, retry, confirm.
- [ ] Jenkins build/test artifact pin digest; không train trong API startup hay tự tải “latest” model khi deploy. Giữ model trước để rollback.
- [ ] Staging đo concurrency/cold start/memory và upload→draft; chốt SLO thực tế trước rollout. Không dùng latency benchmark adapter làm SLO thay thế.
- [ ] Rollout feature flag: shadow trong hạ tầng riêng, không sửa draft từ shadow → nhóm thử JP → mở rộng khi gate pass. So sánh lỗi/chỉnh tay, tỷ lệ review, timeout, drift theo phiên bản; không log ảnh/raw receipt text mặc định.
- [ ] Rollback artifact đã xác minh; nếu chưa có artifact tốt thì tắt JP extraction và cho nhập tay. Không chuyển Gemini/VN/EN fallback ngầm. Deploy production cần yêu cầu triển khai riêng.

**Verify**, trong `frontend`: `npm run lint`, `npm test`. Cả backend/OCR/frontend suite và checklist staging phải xanh; đây mới là bằng chứng phát hành, không phải việc tài liệu này hoàn thành.

## 7. Nhánh mở rộng nếu V1 không đạt

Nếu candidate recall thấp do OCR, tạo crop **chỉ từ train**, nghiên cứu fine-tune recognition tiếng Nhật; dev/test vẫn chạy từ ảnh gốc và đánh giá cả detection + recognition + KIE. Nếu recall tốt nhưng ranker kém trên layout mới, thử model hiểu layout hoặc tăng dữ liệu JP có nhãn. So sánh trên dev với cùng protocol, có budget tài nguyên riêng; không mặc định chuyển sang VLM lớn.

Nếu merchant chủ yếu là logo không được OCR đọc, candidate ranker không thể tự sinh tên đúng. Phải ghi nhận giới hạn, bổ sung recognition/layout phù hợp hoặc để người dùng nhập; không bù bằng danh sách đáp án của test.

Thứ tự ưu tiên: **đo đúng và split sạch → JP candidates → train local KIE → tích hợp một nguồn kết quả → nghiệm thu thực tế**. Không thể hứa đạt 95% chỉ bằng test tay hoặc chỉ bằng đổi `heuristic` thành `local`.
