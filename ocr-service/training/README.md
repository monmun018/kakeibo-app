# Train và đánh giá JP-local

Phạm vi: `llm-jp/jawildtext`, subset `receipt_kie`, hóa đơn JP một trang.
VN/EN chưa đối ứng; không fallback sang AI bên ngoài. Các lệnh dưới đây là
quy trình vận hành, không phải bằng chứng đã train hoặc đạt accuracy 95%.

## 1. Chuẩn bị dữ liệu và OCR

Cài `requirements.txt` và `requirements-training.txt` trong môi trường training.
Từ root repository, chuẩn bị ảnh và nhãn theo revision đã pin:

```bash
python scripts/prepare-jawildtext-jp.py --output ocr-service/data/jp-receipt
cd ocr-service
```

Không dùng `--manifest-only` hoặc `--offline` cho training thật: chúng không tạo
đủ ảnh. Mỗi record phải có ảnh tại `image_path`, tương đối với thư mục manifest.
Loader chỉ đọc thành viên manifest; file JSON còn lại từ lần chia tập cũ bị bỏ qua.
Giữ nguyên split/exposure registry sau khi khóa benchmark; không reseed để chọn
kết quả tốt hơn. Nếu đổi revision, dùng thư mục dữ liệu mới.

Chỉ rõ hai thư mục trọng số Paddle đã chuẩn bị sẵn, cùng cấu hình với runtime:

```bash
export PADDLEOCR_LANG=japan
export PADDLEOCR_DEVICE=cpu
export PADDLEOCR_TEXT_DETECTION_MODEL_NAME=PP-OCRv6_small_det
export PADDLEOCR_TEXT_RECOGNITION_MODEL_NAME=PP-OCRv6_small_rec
export PADDLEOCR_TEXT_DETECTION_MODEL_DIR=/srv/kakeibo/ocr-models/PP-OCRv6_small_det
export PADDLEOCR_TEXT_RECOGNITION_MODEL_DIR=/srv/kakeibo/ocr-models/PP-OCRv6_small_rec
export PADDLEOCR_USE_DOC_ORIENTATION_CLASSIFY=false
export PADDLEOCR_USE_DOC_UNWARPING=false
export PADDLEOCR_USE_TEXTLINE_ORIENTATION=false
python -m training.ocr_cache \
  --manifest data/jp-receipt/split_manifest.json --splits train dev \
  --ocr-cache data/jp-receipt/ocr.jsonl \
  --ocr-identity data/jp-receipt/ocr-identity.json
```

Cache chạy adapter production trên ảnh qua cùng EXIF/RGB/JPEG preprocessing.
Khóa cache gồm hash bytes ảnh gốc, hash các file trọng số, tên model, cấu hình,
phiên bản package và preprocessing. Giữ nguyên confidence thiếu (`null`), `0`,
geometry và thứ tự dòng; không dùng text/polygon ground truth làm OCR.
Nhãn chỉ tham gia sau khi sinh candidate/features, qua value và đối chiếu geometry.
Các model orientation/unwarping phụ chưa được hỗ trợ trong cache có pin.

Cache cũ từ annotation hoặc thiếu identity không hợp lệ và phải tạo lại.
Thay đổi ảnh/model/config làm cache miss; train/evaluate dừng thay vì tự lấy GT.
Cache có thể tiếp tục sau gián đoạn, chỉ tái sử dụng entry khớp identity và hash ảnh.

## 2. Train và đánh giá dev

```bash
python -m training.train \
  --manifest data/jp-receipt/split_manifest.json \
  --ocr-cache data/jp-receipt/ocr.jsonl \
  --ocr-identity data/jp-receipt/ocr-identity.json \
  --output artifacts/jp-kie-v1
python -m training.evaluate --split dev \
  --manifest data/jp-receipt/split_manifest.json \
  --ocr-cache data/jp-receipt/ocr.jsonl \
  --ocr-identity data/jp-receipt/ocr-identity.json \
  --artifact artifacts/jp-kie-v1
```

CLI train chỉ cho phép train/dev, không dùng blind-test để tune. Artifact ghi hash
identity OCR, revision, split fingerprint, calibrator, threshold và checksum ba model.
Evaluate từ chối cache có identity khác artifact. Precision/coverage và accuracy
được tính từ OCR quan sát, gồm cả lỗi đọc ký tự. Latency/throughput báo cáo chỉ là
KIE trên cache, **không** bao gồm image OCR, I/O, queue hoặc thời gian end-to-end.

## 3. Blind-test và bàn giao

Sau khi khóa model/threshold, tạo cache với `--splits blind_test` và cùng identity;
chạy evaluate với `--split blind_test`. Không đưa kết quả blind-test trở lại vòng tune.
Ghi kết quả, số mẫu/mẫu số từng field, paired baseline và artifact digest vào biên bản.
Không suy diễn 95% accuracy từ test unit hay tỷ lệ request không lỗi.

Trước bật JP-local: xác minh runtime dùng đúng trọng số/config/package OCR đã pin,
đo latency từ ảnh thật và chạy [acceptance checklist](../../docs/30_operations/receipt-ocr-validation/jp-local-acceptance.md).
Hiện readiness kiểm tra KIE bundle, không tự xác nhận runtime OCR trùng cache train;
việc đối chiếu identity vẫn là gate vận hành. Mount bundle theo
[hướng dẫn deploy](../deploy/README.md); không commit dữ liệu hóa đơn/cache/model vào Git.
